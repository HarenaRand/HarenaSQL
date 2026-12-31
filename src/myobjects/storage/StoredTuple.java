package myobjects.storage;

import java.util.Objects;

/** Immutable scan result containing a physical address and decoded values. */
public final class StoredTuple {
    private final RecordId recordId;
    private final Tuple tuple;

    StoredTuple(RecordId recordId, Tuple tuple) {
        this.recordId = Objects.requireNonNull(recordId, "recordId");
        this.tuple = Objects.requireNonNull(tuple, "tuple");
    }

    public RecordId getRecordId() { return recordId; }
    public Tuple getTuple() { return tuple; }
}
