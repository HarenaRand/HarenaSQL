package myobjects.storage;

import java.util.Objects;

/** A physical row address, not a business key. Invalid after row deletion. */
public final class RecordId {
    private final PageId pageId;
    private final int slotId;

    public RecordId(PageId pageId, int slotId) {
        this.pageId = Objects.requireNonNull(pageId, "pageId");
        if (pageId.getPageNumber() == 0 || slotId < 0)
            throw new IllegalArgumentException("Invalid record address");
        this.slotId = slotId;
    }

    public PageId getPageId() { return pageId; }
    public int getSlotId() { return slotId; }

    @Override public boolean equals(Object other) {
        if (!(other instanceof RecordId)) return false;
        RecordId id = (RecordId) other;
        return pageId.equals(id.pageId) && slotId == id.slotId;
    }

    @Override public int hashCode() { return 31 * pageId.hashCode() + slotId; }
    @Override public String toString() { return pageId + ":" + slotId; }
}
