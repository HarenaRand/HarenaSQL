package myobjects.storage;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Owns one exclusively locked table file. Page zero stores its schema and id;
 * data page N is at N * PAGE_SIZE. No SQL, tuple interpretation, or cache here.
 * Public I/O operations are serialized within this manager.
 */
public final class DiskManager implements PageStore {
    // Some systems release a process's file locks when ANY channel for that file
    // closes. Reject duplicate opens before creating such a second channel.
    // Access is guarded by DiskManager.class, including factory and close paths.
    private static final Set<Path> OPEN_FILES = new HashSet<Path>();
    private final Path path;
    private final FileChannel channel;
    private final TableFileHeader header;
    private boolean closed;

    private DiskManager(Path path, FileChannel channel, TableFileHeader header) {
        this.path = path;
        this.channel = channel;
        this.header = header;
    }

    /** Never overwrites an existing file. The caller assigns a unique table id. */
    public static synchronized DiskManager create(Path path, int fileId, Schema schema) throws IOException {
        Objects.requireNonNull(path, "path");
        TableFileHeader header = new TableFileHeader(fileId, schema);
        byte[] bytes = header.encode(); // Validate metadata before creating anything.
        Path absolute = path.toAbsolutePath().normalize();
        FileChannel channel = FileChannel.open(absolute, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.READ, StandardOpenOption.WRITE);
        boolean success = false;
        try {
            acquireLock(channel);
            writeFully(channel, ByteBuffer.wrap(bytes), 0);
            channel.force(true);
            Path canonical = absolute.toRealPath();
            DiskManager manager = new DiskManager(canonical, channel, header);
            OPEN_FILES.add(canonical);
            success = true;
            return manager;
        } finally {
            if (!success) channel.close();
        }
    }

    /** Opens only an existing, recognized binary file; never converts text data. */
    public static synchronized DiskManager open(Path path) throws IOException {
        Objects.requireNonNull(path, "path");
        Path absolute = path.toRealPath();
        for (Path existing : OPEN_FILES) {
            if (Files.isSameFile(absolute, existing))
                throw new IOException("Table file is already open in this process");
        }
        FileChannel channel = FileChannel.open(absolute, StandardOpenOption.READ, StandardOpenOption.WRITE);
        boolean success = false;
        try {
            acquireLock(channel);
            validateLength(channel.size());
            byte[] bytes = new byte[StorageConstants.PAGE_SIZE];
            readFully(channel, ByteBuffer.wrap(bytes), 0);
            DiskManager manager = new DiskManager(absolute, channel, TableFileHeader.decode(bytes));
            OPEN_FILES.add(absolute);
            success = true;
            return manager;
        } finally {
            if (!success) channel.close();
        }
    }

    public Path getPath() { return path; }
    public int getFileId() { return header.fileId; }
    public Schema getSchema() { return header.schema; }

    /** Number of data pages; does not include the reserved header page. */
    public synchronized int getPageCount() throws IOException {
        ensureOpen();
        long length = channel.size();
        validateLength(length);
        return (int) (length / StorageConstants.PAGE_SIZE - 1);
    }

    /** Allocates a fully initialized empty data page, without an automatic fsync. */
    public synchronized PageId allocatePage() throws IOException {
        int count = getPageCount();
        if (count == Integer.MAX_VALUE) throw new IOException("Page number limit reached");
        PageId id = new PageId(header.fileId, count + 1);
        long offset = offset(id);
        byte[] bytes = SlottedPage.create(id).toBytes();
        try {
            writeFully(channel, ByteBuffer.wrap(bytes), offset);
        } catch (IOException e) {
            try {
                channel.truncate(offset);
            } catch (IOException rollback) {
                e.addSuppressed(rollback);
            }
            throw e;
        }
        return id;
    }

    public synchronized byte[] readPage(PageId id) throws IOException {
        byte[] result = new byte[StorageConstants.PAGE_SIZE];
        readPage(id, result);
        return result;
    }

    /** The destination remains unchanged on a failed or structurally invalid read. */
    public synchronized void readPage(PageId id, byte[] destination) throws IOException {
        requirePageBuffer(destination);
        requireAllocated(id);
        byte[] snapshot = new byte[StorageConstants.PAGE_SIZE];
        readFully(channel, ByteBuffer.wrap(snapshot), offset(id));
        SlottedPage.fromBytes(id, snapshot);
        System.arraycopy(snapshot, 0, destination, 0, snapshot.length);
    }

    /** Writes an existing page only; call force() for an explicit durability point. */
    public synchronized void writePage(PageId id, byte[] source) throws IOException {
        requirePageBuffer(source);
        requireAllocated(id);
        byte[] snapshot = source.clone();
        SlottedPage.fromBytes(id, snapshot);
        writeFully(channel, ByteBuffer.wrap(snapshot), offset(id));
    }

    public synchronized void force() throws IOException {
        ensureOpen();
        channel.force(true);
    }

    /** Normal shutdown synchronizes writes and always attempts to close the file. */
    @Override public synchronized void close() throws IOException {
        if (closed) return;
        IOException failure = null;
        try {
            channel.force(true);
        } catch (IOException e) {
            failure = e;
        }
        try {
            channel.close(); // Also releases the file lock.
        } catch (IOException e) {
            if (failure == null) failure = e;
            else failure.addSuppressed(e);
        } finally {
            closed = true;
            synchronized (DiskManager.class) {
                OPEN_FILES.remove(path);
            }
        }
        if (failure != null) throw failure;
    }

    private void requireAllocated(PageId id) throws IOException {
        Objects.requireNonNull(id, "pageId");
        int count = getPageCount();
        if (id.getFileId() != header.fileId || id.getPageNumber() == 0 || id.getPageNumber() > count)
            throw new IllegalArgumentException("Page is not allocated in this file: " + id);
    }

    private static void requirePageBuffer(byte[] bytes) {
        Objects.requireNonNull(bytes, "pageBuffer");
        if (bytes.length != StorageConstants.PAGE_SIZE)
            throw new IllegalArgumentException("Page buffers must contain exactly PAGE_SIZE bytes");
    }

    private void ensureOpen() throws IOException {
        if (closed || !channel.isOpen()) throw new IOException("Disk manager is closed");
    }

    private static long offset(PageId id) { return (long) id.getPageNumber() * StorageConstants.PAGE_SIZE; }

    private static void validateLength(long length) throws StorageFormatException {
        if (length < StorageConstants.PAGE_SIZE || length % StorageConstants.PAGE_SIZE != 0
                || length / StorageConstants.PAGE_SIZE - 1 > Integer.MAX_VALUE)
            throw new StorageFormatException("Invalid or truncated table file length");
    }

    private static void acquireLock(FileChannel channel) throws IOException {
        try {
            FileLock lock = channel.tryLock();
            if (lock == null) throw new IOException("Table file is already in use");
        } catch (OverlappingFileLockException e) {
            throw new IOException("Table file is already open in this process", e);
        }
    }

    private static void readFully(FileChannel channel, ByteBuffer destination, long offset) throws IOException {
        while (destination.hasRemaining()) {
            int count = channel.read(destination, offset);
            if (count == -1) throw new EOFException("Incomplete page read");
            if (count == 0) throw new IOException("No progress while reading a page");
            offset += count;
        }
    }

    private static void writeFully(FileChannel channel, ByteBuffer source, long offset) throws IOException {
        while (source.hasRemaining()) {
            int count = channel.write(source, offset);
            if (count <= 0) throw new IOException("No progress while writing a page");
            offset += count;
        }
    }
}
