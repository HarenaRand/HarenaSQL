package myobjects.storage;

import java.io.IOException;
import java.util.*;

/**
 * Fixed-capacity, shared Clock cache and file registry. Successful registration
 * transfers exclusive ownership of a PageStore to this pool. Do not access or
 * close a registered store directly, or register it in another pool.
 * A single monitor serializes metadata, page mutations, and I/O in this version.
 */
public final class BufferPoolManager implements AutoCloseable {
    private static final class Frame {
        SlottedPage page;
        int pins;
        boolean dirty;
        boolean referenced;
    }

    private final Frame[] frames;
    private final Map<PageId, Integer> resident = new HashMap<PageId, Integer>();
    private final Map<Integer, PageStore> files = new LinkedHashMap<Integer, PageStore>();
    private final Map<Integer, Long> versions = new HashMap<Integer, Long>();
    private int clockHand;
    private boolean closed;
    private long hits, reads, writes, evictions, allocations;

    public BufferPoolManager(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("Pool capacity must be positive");
        frames = new Frame[capacity];
        for (int i = 0; i < capacity; i++) frames[i] = new Frame();
    }

    /** A rejected registration leaves ownership with the caller. */
    public synchronized void registerFile(PageStore store) throws IOException {
        ensureOpen();
        Objects.requireNonNull(store, "store");
        int id = store.getFileId();
        if (id < 0 || files.containsKey(id)) throw new IllegalArgumentException("Duplicate or invalid file id: " + id);
        Objects.requireNonNull(store.getSchema(), "schema");
        if (store.getPageCount() < 0) throw new IllegalArgumentException("Invalid data page count");
        files.put(id, store);
        versions.put(id, 0L);
    }

    public synchronized Schema getSchema(int fileId) throws IOException { return store(fileId).getSchema(); }
    public synchronized int getPageCount(int fileId) throws IOException { return store(fileId).getPageCount(); }
    public int getCapacity() { return frames.length; }
    public synchronized int getResidentPageCount() { return resident.size(); }
    public synchronized boolean isCached(PageId id) { return resident.containsKey(id); }
    public synchronized int getPinCount(PageId id) { return resident.containsKey(id) ? frames[resident.get(id)].pins : 0; }
    public synchronized boolean isDirty(PageId id) { return resident.containsKey(id) && frames[resident.get(id)].dirty; }
    public synchronized BufferPoolStats getStats() { return new BufferPoolStats(hits, reads, writes, evictions, allocations); }

    public synchronized PageHandle fetchPage(PageId id) throws IOException {
        Objects.requireNonNull(id, "pageId");
        PageStore source = store(id.getFileId());
        if (id.getPageNumber() == 0) throw new IllegalArgumentException("Page zero is not a data page");
        Integer index = resident.get(id);
        if (index != null) {
            Frame frame = frames[index];
            if (frame.pins == Integer.MAX_VALUE) throw new IllegalStateException("Pin count limit reached");
            frame.pins++;
            frame.referenced = true;
            hits++;
            return new PageHandle(this, id);
        }
        int available = findFrame(); // Fail before doing I/O when every frame is pinned.
        SlottedPage incoming = SlottedPage.fromBytes(id, source.readPage(id));
        reads++;
        writeVictim(frames[available]);
        return install(available, incoming);
    }

    /** Reserve a frame before extending the file; a full pinned pool allocates nothing. */
    public synchronized PageHandle newPage(int fileId) throws IOException {
        PageStore target = store(fileId);
        int available = findFrame();
        writeVictim(frames[available]);
        PageId id = target.allocatePage();
        if (id.getFileId() != fileId || id.getPageNumber() == 0 || resident.containsKey(id))
            throw new IOException("Page store returned an invalid allocated page id");
        allocations++;
        changed(fileId);
        return install(available, SlottedPage.create(id));
    }

    /** May flush a pinned page: mutations cannot run concurrently with this method. */
    public synchronized void flushPage(PageId id) throws IOException {
        ensureOpen();
        Integer index = resident.get(id);
        if (index == null) throw new NoSuchElementException("Page is not cached");
        Frame frame = frames[index];
        PageStore target = store(id.getFileId());
        if (frame.dirty) write(frame, target);
        target.force();
        frame.dirty = false; // A write or force failure must not falsely clear dirty state.
    }

    /** Also forces files whose modified pages have already been evicted. */
    public synchronized void flushAll() throws IOException {
        ensureOpen();
        for (Frame frame : frames)
            if (frame.page != null && frame.dirty) write(frame, store(frame.page.getPageId().getFileId()));
        for (PageStore target : files.values()) target.force();
        for (Frame frame : frames) frame.dirty = false;
    }

    /**
     * Refuses to discard outstanding handles. A flush failure keeps the pool open
     * and dirty frames available for retry; no files are closed on that path.
     */
    @Override public synchronized void close() throws IOException {
        if (closed) return;
        for (Frame frame : frames)
            if (frame.pins > 0) throw new IllegalStateException("Close page handles before closing the pool");
        flushAll();
        IOException failure = null;
        for (PageStore target : files.values()) {
            try { target.close(); }
            catch (IOException e) {
                if (failure == null) failure = e;
                else failure.addSuppressed(e);
            }
        }
        resident.clear();
        files.clear();
        versions.clear();
        for (Frame frame : frames) frame.page = null;
        closed = true;
        if (failure != null) throw failure;
    }

    synchronized byte[] read(PageHandle handle, RecordId id) throws IOException { return require(handle).page.read(id); }
    synchronized List<RecordId> recordIds(PageHandle handle) throws IOException { return require(handle).page.getRecordIds(); }
    synchronized int freeSpace(PageHandle handle) throws IOException { return require(handle).page.getTotalFreeSpace(); }
    synchronized int liveCount(PageHandle handle) throws IOException { return require(handle).page.getLiveCount(); }
    synchronized byte[] snapshot(PageHandle handle) throws IOException { return require(handle).page.toBytes(); }

    synchronized RecordId insert(PageHandle handle, byte[] bytes) throws IOException {
        Frame frame = require(handle);
        RecordId id = frame.page.insert(bytes);
        markChanged(frame);
        return id;
    }

    synchronized void update(PageHandle handle, RecordId id, byte[] bytes) throws IOException {
        Frame frame = require(handle);
        frame.page.update(id, bytes);
        markChanged(frame);
    }

    synchronized void delete(PageHandle handle, RecordId id) throws IOException {
        Frame frame = require(handle);
        frame.page.delete(id);
        markChanged(frame);
    }

    synchronized void compact(PageHandle handle) throws IOException {
        Frame frame = require(handle);
        frame.page.compact();
        markChanged(frame);
    }

    synchronized void release(PageHandle handle) {
        if (handle.owner != this) throw new IllegalArgumentException("Foreign page handle");
        if (handle.closed) return;
        Integer index = resident.get(handle.pageId);
        if (index == null || frames[index].pins <= 0) throw new IllegalStateException("Invalid page pin state");
        frames[index].pins--;
        handle.closed = true;
    }

    synchronized long version(int fileId) throws IOException {
        store(fileId);
        return versions.get(fileId);
    }

    private Frame require(PageHandle handle) throws IOException {
        ensureOpen();
        if (handle.owner != this || handle.closed) throw new IllegalStateException("Page handle is closed or foreign");
        Integer index = resident.get(handle.pageId);
        if (index == null || frames[index].pins <= 0) throw new IllegalStateException("Page is not pinned");
        return frames[index];
    }

    private void markChanged(Frame frame) {
        frame.dirty = true;
        frame.referenced = true;
        changed(frame.page.getPageId().getFileId());
    }

    private void changed(int fileId) { versions.put(fileId, versions.get(fileId) + 1); }

    private PageStore store(int fileId) throws IOException {
        ensureOpen();
        PageStore target = files.get(fileId);
        if (target == null) throw new IllegalArgumentException("Unregistered file id: " + fileId);
        return target;
    }

    private int findFrame() {
        for (int i = 0; i < frames.length; i++) if (frames[i].page == null) return i;
        for (long visited = 0; visited < 2L * frames.length; visited++) {
            int index = clockHand;
            clockHand = (clockHand + 1) % frames.length;
            Frame frame = frames[index];
            if (frame.pins > 0) continue;
            if (frame.referenced) frame.referenced = false;
            else return index;
        }
        throw new BufferPoolExhaustedException();
    }

    private void write(Frame frame, PageStore target) throws IOException {
        target.writePage(frame.page.getPageId(), frame.page.toBytes());
        writes++;
    }

    private void writeVictim(Frame frame) throws IOException {
        if (frame.page != null && frame.dirty) {
            write(frame, store(frame.page.getPageId().getFileId()));
            frame.dirty = false;
        }
    }

    private PageHandle install(int index, SlottedPage page) {
        Frame frame = frames[index];
        if (frame.page != null) {
            resident.remove(frame.page.getPageId());
            evictions++;
        }
        frame.page = page;
        frame.pins = 1;
        frame.dirty = false;
        frame.referenced = true;
        resident.put(page.getPageId(), index);
        return new PageHandle(this, page.getPageId());
    }

    private void ensureOpen() throws IOException {
        if (closed) throw new IOException("Buffer pool is closed");
    }
}
