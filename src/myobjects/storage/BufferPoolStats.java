package myobjects.storage;

/** Immutable counters for successful I/O and replacement decisions. */
public final class BufferPoolStats {
    private final long hits;
    private final long reads;
    private final long writes;
    private final long evictions;
    private final long allocations;

    BufferPoolStats(long hits, long reads, long writes, long evictions, long allocations) {
        this.hits = hits;
        this.reads = reads;
        this.writes = writes;
        this.evictions = evictions;
        this.allocations = allocations;
    }

    public long getHits() { return hits; }
    public long getReads() { return reads; }
    public long getWrites() { return writes; }
    public long getEvictions() { return evictions; }
    public long getAllocations() { return allocations; }
}
