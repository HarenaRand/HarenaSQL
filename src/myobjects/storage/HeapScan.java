package myobjects.storage;

import java.io.IOException;
import java.util.*;

/**
 * Checked-I/O cursor with at most one page's slot directory retained in memory.
 * Any mutation of the same table in this pool invalidates it (no MVCC snapshot).
 */
public final class HeapScan implements AutoCloseable {
    private final BufferPoolManager pool;
    private final int fileId;
    private final TupleCodec codec;
    private final int lastPage;
    private final long expectedVersion;
    private long nextPage = 1;
    private List<RecordId> records = Collections.emptyList();
    private int position;
    private boolean closed;

    HeapScan(BufferPoolManager pool, int fileId, TupleCodec codec, int lastPage, long expectedVersion) {
        this.pool = pool;
        this.fileId = fileId;
        this.codec = codec;
        this.lastPage = lastPage;
        this.expectedVersion = expectedVersion;
    }

    public boolean hasNext() throws IOException {
        synchronized (pool) {
            ensureValid();
            while (position == records.size()) {
                if (nextPage > lastPage) return false;
                try (PageHandle page = pool.fetchPage(new PageId(fileId, (int) nextPage))) {
                    records = page.getRecordIds();
                    position = 0;
                }
                nextPage++;
            }
            return true;
        }
    }

    public StoredTuple next() throws IOException {
        synchronized (pool) {
            if (!hasNext()) throw new NoSuchElementException("End of table scan");
            RecordId id = records.get(position);
            Tuple tuple;
            try (PageHandle page = pool.fetchPage(id.getPageId())) {
                tuple = codec.decode(page.read(id));
            }
            position++;
            return new StoredTuple(id, tuple);
        }
    }

    @Override public void close() {
        synchronized (pool) {
            closed = true;
            records = Collections.emptyList();
        }
    }

    private void ensureValid() throws IOException {
        if (closed) throw new IllegalStateException("Table scan is closed");
        if (pool.version(fileId) != expectedVersion)
            throw new ConcurrentModificationException("Table was modified during the scan");
    }
}
