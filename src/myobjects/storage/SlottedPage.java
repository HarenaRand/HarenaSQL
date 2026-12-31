package myobjects.storage;

import java.nio.ByteBuffer;
import java.util.*;

/**
 * Version 1 data page: a 32-byte header, 8-byte slots growing forward, records
 * growing backward. Deleted slot numbers are not reused in this version.
 * Instances are mutable and require external synchronization when shared.
 */
public final class SlottedPage {
    public static final int HEADER_SIZE = 32;
    public static final int SLOT_SIZE = 8;
    public static final int MAX_RECORD_SIZE = StorageConstants.PAGE_SIZE - HEADER_SIZE - SLOT_SIZE;
    private static final int MAGIC = 0x48535047; // HSPG
    private static final int SLOT_COUNT = 16;
    private static final int DATA_START = 20;
    private static final int LIVE_COUNT = 24;
    private final PageId pageId;
    private final byte[] data;
    private final ByteBuffer buffer;

    private SlottedPage(PageId pageId, byte[] data) {
        this.pageId = Objects.requireNonNull(pageId, "pageId");
        if (pageId.getPageNumber() == 0) throw new IllegalArgumentException("Page zero is reserved");
        this.data = data;
        this.buffer = ByteBuffer.wrap(data).order(StorageConstants.BYTE_ORDER);
    }

    public static SlottedPage create(PageId id) {
        SlottedPage page = new SlottedPage(id, new byte[StorageConstants.PAGE_SIZE]);
        page.buffer.putInt(0, MAGIC);
        page.buffer.putInt(4, StorageConstants.FORMAT_VERSION);
        page.buffer.putInt(8, id.getFileId());
        page.buffer.putInt(12, id.getPageNumber());
        page.buffer.putInt(DATA_START, StorageConstants.PAGE_SIZE);
        return page;
    }

    /** Validate a snapshot before making it available for reads or mutations. */
    public static SlottedPage fromBytes(PageId expectedId, byte[] bytes) throws StorageFormatException {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length != StorageConstants.PAGE_SIZE)
            throw new StorageFormatException("Invalid page length");
        SlottedPage page = new SlottedPage(expectedId, bytes.clone());
        page.validate();
        return page;
    }

    public PageId getPageId() { return pageId; }
    public int getSlotCount() { return buffer.getInt(SLOT_COUNT); }
    public int getLiveCount() { return buffer.getInt(LIVE_COUNT); }
    public byte[] toBytes() { return data.clone(); }

    /** Free contiguous bytes, before accounting for a possible new slot. */
    public int getContiguousFreeSpace() {
        return buffer.getInt(DATA_START) - directoryEnd();
    }

    /** Free bytes after compaction, before accounting for a possible new slot. */
    public int getTotalFreeSpace() {
        int used = 0;
        for (int slot = 0; slot < getSlotCount(); slot++) {
            int length = length(slot);
            if (length > 0) used += length;
        }
        return StorageConstants.PAGE_SIZE - directoryEnd() - used;
    }

    public RecordId insert(byte[] record) {
        validateRecord(record);
        if ((long) record.length + SLOT_SIZE > getTotalFreeSpace()) throw new PageFullException();
        if (record.length + SLOT_SIZE > getContiguousFreeSpace()) compact();
        int slot = getSlotCount();
        int start = buffer.getInt(DATA_START) - record.length;
        System.arraycopy(record, 0, data, start, record.length);
        buffer.putInt(slotOffset(slot), start);
        buffer.putInt(slotOffset(slot) + 4, record.length);
        buffer.putInt(SLOT_COUNT, slot + 1);
        buffer.putInt(LIVE_COUNT, getLiveCount() + 1);
        buffer.putInt(DATA_START, start);
        return new RecordId(pageId, slot);
    }

    public byte[] read(RecordId id) {
        int slot = requireLiveSlot(id);
        int offset = buffer.getInt(slotOffset(slot));
        return Arrays.copyOfRange(data, offset, offset + length(slot));
    }

    public void delete(RecordId id) {
        int slot = requireLiveSlot(id);
        int offset = buffer.getInt(slotOffset(slot));
        Arrays.fill(data, offset, offset + length(slot), (byte) 0);
        buffer.putInt(slotOffset(slot), 0);
        buffer.putInt(slotOffset(slot) + 4, -1);
        buffer.putInt(LIVE_COUNT, getLiveCount() - 1);
    }

    /** An oversized replacement is rejected before any page byte is changed. */
    public void update(RecordId id, byte[] record) {
        int slot = requireLiveSlot(id);
        validateRecord(record);
        if (record.length > getTotalFreeSpace() + length(slot)) throw new PageFullException();
        rebuild(slot, record);
    }

    public void compact() { rebuild(-1, null); }

    public List<RecordId> getRecordIds() {
        List<RecordId> ids = new ArrayList<RecordId>(getLiveCount());
        for (int slot = 0; slot < getSlotCount(); slot++)
            if (length(slot) > 0) ids.add(new RecordId(pageId, slot));
        return Collections.unmodifiableList(ids);
    }

    private void rebuild(int replacementSlot, byte[] replacement) {
        byte[] packed = new byte[StorageConstants.PAGE_SIZE];
        System.arraycopy(data, 0, packed, 0, HEADER_SIZE);
        ByteBuffer target = ByteBuffer.wrap(packed).order(StorageConstants.BYTE_ORDER);
        int start = StorageConstants.PAGE_SIZE;
        for (int slot = 0; slot < getSlotCount(); slot++) {
            int length = length(slot);
            if (length == -1) {
                target.putInt(slotOffset(slot) + 4, -1);
                continue;
            }
            int size = slot == replacementSlot ? replacement.length : length;
            start -= size;
            if (slot == replacementSlot) System.arraycopy(replacement, 0, packed, start, size);
            else System.arraycopy(data, buffer.getInt(slotOffset(slot)), packed, start, size);
            target.putInt(slotOffset(slot), start);
            target.putInt(slotOffset(slot) + 4, size);
        }
        target.putInt(DATA_START, start);
        System.arraycopy(packed, 0, data, 0, packed.length);
    }

    private void validateRecord(byte[] record) {
        Objects.requireNonNull(record, "record");
        if (record.length == 0) throw new IllegalArgumentException("Empty record");
        if (record.length > MAX_RECORD_SIZE) throw new PageFullException();
    }

    private int requireLiveSlot(RecordId id) {
        Objects.requireNonNull(id, "recordId");
        if (!pageId.equals(id.getPageId())) throw new IllegalArgumentException("Record belongs to another page");
        int slot = id.getSlotId();
        if (slot >= getSlotCount()) throw new NoSuchElementException("Unknown slot");
        if (length(slot) == -1) throw new NoSuchElementException("Deleted record");
        return slot;
    }

    private int slotOffset(int slot) { return HEADER_SIZE + slot * SLOT_SIZE; }
    private int length(int slot) { return buffer.getInt(slotOffset(slot) + 4); }
    private int directoryEnd() { return slotOffset(getSlotCount()); }

    private void validate() throws StorageFormatException {
        if (buffer.getInt(0) != MAGIC || buffer.getInt(4) != StorageConstants.FORMAT_VERSION)
            throw new StorageFormatException("Unsupported data page format");
        if (buffer.getInt(8) != pageId.getFileId() || buffer.getInt(12) != pageId.getPageNumber())
            throw new StorageFormatException("Data page identity mismatch");
        int count = getSlotCount();
        if (count < 0 || count > (StorageConstants.PAGE_SIZE - HEADER_SIZE) / SLOT_SIZE)
            throw new StorageFormatException("Invalid slot count");
        int start = buffer.getInt(DATA_START);
        if (start < directoryEnd() || start > StorageConstants.PAGE_SIZE || buffer.getInt(28) != 0)
            throw new StorageFormatException("Invalid page boundaries or flags");
        List<int[]> ranges = new ArrayList<int[]>();
        for (int slot = 0; slot < count; slot++) {
            int offset = buffer.getInt(slotOffset(slot));
            int size = length(slot);
            if (size == -1 && offset == 0) continue;
            if (size <= 0 || offset < start || (long) offset + size > StorageConstants.PAGE_SIZE)
                throw new StorageFormatException("Invalid slot boundaries");
            ranges.add(new int[] {offset, offset + size});
        }
        if (ranges.size() != getLiveCount()) throw new StorageFormatException("Invalid live record count");
        Collections.sort(ranges, (a, b) -> Integer.compare(a[0], b[0]));
        int previousEnd = start;
        for (int[] range : ranges) {
            if (range[0] < previousEnd) throw new StorageFormatException("Overlapping records");
            previousEnd = range[1];
        }
    }
}
