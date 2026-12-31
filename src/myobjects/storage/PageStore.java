package myobjects.storage;

import java.io.IOException;

/** Table-file I/O contract used by the pool, also allowing deterministic failure tests. */
public interface PageStore extends AutoCloseable {
    int getFileId();
    Schema getSchema();
    int getPageCount() throws IOException;
    /** Returns a new, initialized data page belonging to this file. */
    PageId allocatePage() throws IOException;
    byte[] readPage(PageId id) throws IOException;
    void writePage(PageId id, byte[] bytes) throws IOException;
    void force() throws IOException;
    @Override void close() throws IOException;
}
