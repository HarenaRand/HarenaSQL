package myobjects.storage;

/** All frames are pinned: no eviction or disk allocation has been attempted. */
public final class BufferPoolExhaustedException extends IllegalStateException {
    private static final long serialVersionUID = 1L;

    public BufferPoolExhaustedException() { super("All buffer pool frames are pinned"); }
}
