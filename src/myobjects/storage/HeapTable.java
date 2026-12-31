package myobjects.storage;

import java.io.IOException;
import java.util.Objects;

/**
 * Unordered records spanning data pages. Uses the shared pool exclusively and
 * does not own it. There is no sentinel row, generated Java class, or SQL here.
 */
public final class HeapTable {
    private final BufferPoolManager pool;
    private final int fileId;
    private final TupleCodec codec;

    public HeapTable(BufferPoolManager pool, int fileId) throws IOException {
        this.pool = Objects.requireNonNull(pool, "pool");
        this.fileId = fileId;
        this.codec = new TupleCodec(pool.getSchema(fileId));
    }

    public int getFileId() { return fileId; }
    public Schema getSchema() { return codec.getSchema(); }
    public int getPageCount() throws IOException { return pool.getPageCount(fileId); }

    /** Linear free-space search; each inspected page is released before the next. */
    public RecordId insert(Tuple tuple) throws IOException {
        synchronized (pool) {
            byte[] bytes = encodeForPage(tuple);
            int count = pool.getPageCount(fileId);
            for (int number = 1; number <= count; number++) {
                try (PageHandle page = pool.fetchPage(new PageId(fileId, number))) {
                    if (bytes.length + SlottedPage.SLOT_SIZE <= page.getTotalFreeSpace())
                        return page.insert(bytes);
                }
                if (number == Integer.MAX_VALUE) break;
            }
            try (PageHandle page = pool.newPage(fileId)) {
                return page.insert(bytes);
            }
        }
    }

    public Tuple read(RecordId id) throws IOException {
        synchronized (pool) {
            requireOwnRecord(id);
            try (PageHandle page = pool.fetchPage(id.getPageId())) {
                return codec.decode(page.read(id));
            }
        }
    }

    /** Grows in the same page when possible; never silently moves a record id. */
    public void update(RecordId id, Tuple tuple) throws IOException {
        synchronized (pool) {
            requireOwnRecord(id);
            byte[] bytes = encodeForPage(tuple);
            try (PageHandle page = pool.fetchPage(id.getPageId())) {
                page.update(id, bytes);
            }
        }
    }

    public void delete(RecordId id) throws IOException {
        synchronized (pool) {
            requireOwnRecord(id);
            try (PageHandle page = pool.fetchPage(id.getPageId())) {
                page.delete(id);
            }
        }
    }

    /** Streaming, fail-fast cursor; no page pin survives a cursor method call. */
    public HeapScan scan() throws IOException {
        synchronized (pool) {
            return new HeapScan(pool, fileId, codec, pool.getPageCount(fileId), pool.version(fileId));
        }
    }

    private byte[] encodeForPage(Tuple tuple) {
        if (codec.encodedSize(tuple) > SlottedPage.MAX_RECORD_SIZE) throw new PageFullException();
        return codec.encode(tuple);
    }

    private void requireOwnRecord(RecordId id) {
        Objects.requireNonNull(id, "recordId");
        if (id.getPageId().getFileId() != fileId) throw new IllegalArgumentException("Record belongs to another table");
    }
}
