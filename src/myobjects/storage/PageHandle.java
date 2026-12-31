package myobjects.storage;

import java.io.IOException;
import java.util.List;

/**
 * One pin on a resident page. No mutable page escapes this handle: mutations go
 * through the pool, which marks them dirty. All access after close is refused.
 */
public final class PageHandle implements AutoCloseable {
    final BufferPoolManager owner;
    final PageId pageId;
    boolean closed; // Accessed only under the owning pool's monitor.

    PageHandle(BufferPoolManager owner, PageId pageId) {
        this.owner = owner;
        this.pageId = pageId;
    }

    public PageId getPageId() { return pageId; }
    public byte[] read(RecordId id) throws IOException { return owner.read(this, id); }
    public RecordId insert(byte[] bytes) throws IOException { return owner.insert(this, bytes); }
    public void update(RecordId id, byte[] bytes) throws IOException { owner.update(this, id, bytes); }
    public void delete(RecordId id) throws IOException { owner.delete(this, id); }
    public void compact() throws IOException { owner.compact(this); }
    public List<RecordId> getRecordIds() throws IOException { return owner.recordIds(this); }
    public int getTotalFreeSpace() throws IOException { return owner.freeSpace(this); }
    public int getLiveCount() throws IOException { return owner.liveCount(this); }
    /** Independent snapshot; changing these bytes cannot bypass dirty tracking. */
    public byte[] toBytes() throws IOException { return owner.snapshot(this); }
    @Override public void close() { owner.release(this); }
}
