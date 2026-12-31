import myobjects.storage.*;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;

/** Standalone storage tests: no SQL, network, runtime files, or external library. */
public class StoragePart1Test {
    private static int checks;
    private static final Schema SCHEMA = new Schema(new Column("id", ColumnType.INT),
            new Column("price", ColumnType.DOUBLE), new Column("name", ColumnType.STRING),
            new Column("added", ColumnType.DATE));

    private interface Action { void run() throws Exception; }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }

    private static void equalBytes(byte[] expected, byte[] actual, String message) {
        check(Arrays.equals(expected, actual), message);
    }

    private static void rejects(Class<? extends Throwable> type, Action action) throws Exception {
        try {
            action.run();
        } catch (Exception e) {
            if (!type.isInstance(e)) throw new AssertionError("Expected " + type.getSimpleName(), e);
            checks++;
            return;
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    private static byte[] filled(int size, int value) {
        byte[] bytes = new byte[size];
        Arrays.fill(bytes, (byte) value);
        return bytes;
    }

    private static byte[] withInt(byte[] bytes, int offset, int value) {
        byte[] copy = bytes.clone();
        ByteBuffer.wrap(copy).order(StorageConstants.BYTE_ORDER).putInt(offset, value);
        return copy;
    }

    private static void testContracts() throws Exception {
        PageId id = new PageId(4, 2);
        Map<PageId, String> pages = new HashMap<PageId, String>();
        pages.put(id, "page");
        check("page".equals(pages.get(new PageId(4, 2))), "Page identities must be usable as cache keys");
        check(!id.equals(new PageId(5, 2)), "Page numbers in different files must not alias");
        check(new RecordId(id, 3).equals(new RecordId(new PageId(4, 2), 3)), "Record identity");
        rejects(IllegalArgumentException.class, () -> new PageId(-1, 1));
        rejects(IllegalArgumentException.class, () -> new PageId(1, -1));
        rejects(IllegalArgumentException.class, () -> new RecordId(id, -1));
        rejects(IllegalArgumentException.class, () -> new RecordId(new PageId(1, 0), 0));
        rejects(IllegalArgumentException.class, () -> new Schema());
        rejects(IllegalArgumentException.class, () -> new Schema(new Column("id", ColumnType.INT),
                new Column("id", ColumnType.STRING)));
        Column[] columns = {new Column("original", ColumnType.INT)};
        Schema schema = new Schema(columns);
        columns[0] = new Column("changed", ColumnType.DATE);
        check(schema.getColumn(0).getName().equals("original"), "Schema copies its inputs");
        rejects(UnsupportedOperationException.class, () -> schema.getColumns().clear());
        Object[] values = {7};
        Tuple tuple = new Tuple(values);
        values[0] = 9;
        tuple.toArray()[0] = 11;
        check(tuple.get(0).equals(7), "Tuple copies its inputs and outputs");
        rejects(IllegalArgumentException.class, () -> new Tuple(new java.util.Date()));
    }

    private static void testCodec() throws Exception {
        TupleCodec codec = new TupleCodec(SCHEMA);
        Tuple fixture = new Tuple(0x01020304, 1.5, "Aé", LocalDate.ofEpochDay(-1));
        byte[] bytes = codec.encode(fixture);
        StringBuilder hex = new StringBuilder();
        for (byte value : bytes) hex.append(String.format("%02x", value & 0xff));
        check(hex.toString().equals("00010203043ff80000000000000000000341c3a9ffffffffffffffff"),
                "Binary fixture must retain byte order, UTF-8 lengths, and date representation");
        check(codec.encodedSize(fixture) == bytes.length, "Exact encoded size");
        check(codec.decode(bytes).equals(fixture), "Mixed tuple round trip");
        equalBytes(bytes, codec.encode(fixture), "Deterministic encoding");

        Tuple unicode = new Tuple(Integer.MIN_VALUE, -0.0,
                "été / 日本語 / " + new String(Character.toChars(0x1f642)) + "\n#!#" + (char) 0,
                LocalDate.of(2000, 2, 29));
        check(codec.decode(codec.encode(unicode)).equals(unicode), "UTF-8 and separator-independent storage");
        check(codec.encodedSize(unicode) == codec.encode(unicode).length, "UTF-8 byte size, not character count");
        Tuple allNull = new Tuple(null, null, null, null);
        equalBytes(new byte[] {15}, codec.encode(allNull), "Nulls have a bitmap and no payload");
        check(codec.decode(codec.encode(allNull)).equals(allNull), "All-null round trip");
        TupleCodec strings = new TupleCodec(new Schema(new Column("a", ColumnType.STRING),
                new Column("b", ColumnType.STRING), new Column("c", ColumnType.STRING)));
        Tuple distinct = new Tuple(null, "", "null");
        check(strings.decode(strings.encode(distinct)).equals(distinct), "Null, empty, and literal null remain distinct");
        for (LocalDate date : new LocalDate[] {LocalDate.MIN, LocalDate.MAX}) {
            Tuple tuple = new Tuple(Integer.MAX_VALUE, Double.NaN, "date", date);
            check(codec.decode(codec.encode(tuple)).equals(tuple), "Full civil date range and canonical NaN");
        }
        for (double value : new double[] {Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Double.MIN_VALUE}) {
            Tuple tuple = new Tuple(0, value, "", LocalDate.ofEpochDay(0));
            check(codec.decode(codec.encode(tuple)).equals(tuple), "IEEE 754 double round trip");
        }
        Column[] columns = new Column[9];
        Object[] values = new Object[9];
        for (int i = 0; i < columns.length; i++) {
            columns[i] = new Column("c" + i, ColumnType.INT);
            values[i] = i == 0 || i == 8 ? null : i;
        }
        TupleCodec wide = new TupleCodec(new Schema(columns));
        byte[] wideBytes = wide.encode(new Tuple(values));
        check(wideBytes[0] == 1 && wideBytes[1] == 1, "Null bitmap spans multiple bytes");
        check(wide.decode(wideBytes).equals(new Tuple(values)), "Multi-byte bitmap round trip");
        rejects(IllegalArgumentException.class, () -> codec.encode(new Tuple(1)));
        rejects(IllegalArgumentException.class, () -> codec.encode(new Tuple("wrong", 1.0, "", null)));
        rejects(IllegalArgumentException.class, () -> strings.encode(new Tuple(null, "\ud800", "")));
        rejects(StorageFormatException.class, () -> codec.decode(new byte[0]));
        rejects(StorageFormatException.class, () -> codec.decode(Arrays.copyOf(bytes, bytes.length - 1)));
        rejects(StorageFormatException.class, () -> codec.decode(Arrays.copyOf(bytes, bytes.length + 1)));
        rejects(StorageFormatException.class, () -> codec.decode(new byte[] {(byte) 0x8f}));
        rejects(StorageFormatException.class, () -> codec.decode(withInt(bytes, 13, -1)));
        rejects(StorageFormatException.class, () -> codec.decode(withInt(bytes, 13, Integer.MAX_VALUE)));
        byte[] malformed = bytes.clone();
        malformed[17] = (byte) 0xc3;
        malformed[18] = 0x28;
        rejects(StorageFormatException.class, () -> codec.decode(malformed));
        byte[] badDate = bytes.clone();
        ByteBuffer.wrap(badDate).putLong(badDate.length - 8, Long.MAX_VALUE);
        rejects(StorageFormatException.class, () -> codec.decode(badDate));
    }

    private static void testPages() throws Exception {
        PageId id = new PageId(7, 1);
        SlottedPage page = SlottedPage.create(id);
        check(page.getSlotCount() == 0 && page.getLiveCount() == 0, "New page is empty");
        check(page.getTotalFreeSpace() == StorageConstants.PAGE_SIZE - SlottedPage.HEADER_SIZE, "Empty page free space");
        byte[] input = filled(1000, 1);
        RecordId first = page.insert(input);
        input[0] = 42;
        equalBytes(filled(1000, 1), page.read(first), "Insertion copies bytes");
        page.read(first)[0] = 13;
        equalBytes(filled(1000, 1), page.read(first), "Reads return snapshots");
        RecordId middle = page.insert(filled(1000, 2));
        RecordId last = page.insert(filled(1000, 3));
        page.delete(middle);
        check(page.getTotalFreeSpace() > page.getContiguousFreeSpace(), "Deletion leaves reclaimable fragmented space");
        rejects(NoSuchElementException.class, () -> page.read(middle));
        RecordId added = page.insert(filled(1500, 4));
        equalBytes(filled(1000, 1), page.read(first), "Insertion compaction preserves first record id");
        equalBytes(filled(1000, 3), page.read(last), "Insertion compaction preserves last record id");
        check(added.getSlotId() > last.getSlotId(), "Deleted slot ids are not recycled in v1");
        page.update(first, filled(1200, 5));
        equalBytes(filled(1200, 5), page.read(first), "Growing update preserves record id");
        byte[] before = page.toBytes();
        rejects(PageFullException.class, () -> page.update(first, filled(2000, 6)));
        equalBytes(before, page.toBytes(), "Rejected update is byte-for-byte unchanged");
        page.update(first, filled(10, 7));
        page.compact();
        equalBytes(filled(10, 7), page.read(first), "Shrinking update retains new bytes");
        equalBytes(filled(1000, 3), page.read(last), "Compaction retains another record");
        equalBytes(filled(1500, 4), page.read(added), "Compaction retains inserted record");
        check(page.getTotalFreeSpace() == page.getContiguousFreeSpace(), "Compaction removes payload holes");
        check(page.getRecordIds().size() == 3 && page.getLiveCount() == 3, "Live records exclude tombstones");
        rejects(UnsupportedOperationException.class, () -> page.getRecordIds().clear());
        rejects(IllegalArgumentException.class, () -> page.read(new RecordId(new PageId(8, 1), 0)));
        rejects(NoSuchElementException.class, () -> page.read(new RecordId(id, 99)));
        rejects(NoSuchElementException.class, () -> page.delete(middle));
        rejects(IllegalArgumentException.class, () -> page.insert(new byte[0]));
        rejects(IllegalArgumentException.class, () -> SlottedPage.create(new PageId(1, 0)));
        byte[] snapshot = page.toBytes();
        SlottedPage loaded = SlottedPage.fromBytes(id, snapshot);
        snapshot[0] = 0;
        equalBytes(page.toBytes(), loaded.toBytes(), "Page loading copies bytes");

        SlottedPage full = SlottedPage.create(new PageId(7, 2));
        RecordId maximum = full.insert(filled(SlottedPage.MAX_RECORD_SIZE, 9));
        check(full.getContiguousFreeSpace() == 0, "Maximum-size record exactly fills a page");
        byte[] fullBytes = full.toBytes();
        rejects(PageFullException.class, () -> full.insert(new byte[] {1}));
        rejects(PageFullException.class, () -> full.update(maximum, new byte[SlottedPage.MAX_RECORD_SIZE + 1]));
        equalBytes(fullBytes, full.toBytes(), "Full-page failures preserve all bytes");
        full.delete(maximum);
        full.compact();
        RecordId replacement = full.insert(new byte[SlottedPage.MAX_RECORD_SIZE - SlottedPage.SLOT_SIZE]);
        check(replacement.getSlotId() == 1 && full.getLiveCount() == 1, "Deleted directory entries still consume space");

        byte[] valid = page.toBytes();
        for (int[] corruption : new int[][] {{0, 0}, {4, 2}, {8, 8}, {12, 2}, {16, -1},
                {16, Integer.MAX_VALUE}, {20, 0}, {24, 999}, {28, 1}, {32, 0}, {36, -2}}) {
            byte[] invalid = withInt(valid, corruption[0], corruption[1]);
            rejects(StorageFormatException.class, () -> SlottedPage.fromBytes(id, invalid));
        }
        byte[] overlap = withInt(valid, 32 + 2 * SlottedPage.SLOT_SIZE,
                ByteBuffer.wrap(valid).getInt(32));
        rejects(StorageFormatException.class, () -> SlottedPage.fromBytes(id, overlap));
        rejects(StorageFormatException.class, () -> SlottedPage.fromBytes(id, new byte[12]));
    }

    private static void testRandomPageOperations() throws Exception {
        Random random = new Random(20261231L);
        SlottedPage page = SlottedPage.create(new PageId(9, 1));
        Map<RecordId, byte[]> model = new LinkedHashMap<RecordId, byte[]>();
        for (int iteration = 0; iteration < 300; iteration++) {
            int operation = random.nextInt(4);
            byte[] before = page.toBytes();
            if (operation == 0 || model.isEmpty()) {
                byte[] bytes = filled(1 + random.nextInt(700), random.nextInt(256));
                try {
                    model.put(page.insert(bytes), bytes);
                } catch (PageFullException e) {
                    equalBytes(before, page.toBytes(), "Rejected random insert is unchanged");
                }
            } else {
                List<RecordId> ids = new ArrayList<RecordId>(model.keySet());
                RecordId id = ids.get(random.nextInt(ids.size()));
                if (operation == 1) {
                    page.delete(id);
                    model.remove(id);
                } else if (operation == 2) {
                    byte[] bytes = filled(1 + random.nextInt(1200), random.nextInt(256));
                    try {
                        page.update(id, bytes);
                        model.put(id, bytes);
                    } catch (PageFullException e) {
                        equalBytes(before, page.toBytes(), "Rejected random update is unchanged");
                    }
                } else page.compact();
            }
            page = SlottedPage.fromBytes(page.getPageId(), page.toBytes());
            check(page.getLiveCount() == model.size(), "Random operation live count");
            check(new HashSet<RecordId>(page.getRecordIds()).equals(model.keySet()), "Random operation record ids");
            for (Map.Entry<RecordId, byte[]> record : model.entrySet())
                equalBytes(record.getValue(), page.read(record.getKey()), "Random operation payload preservation");
        }
    }

    private static void testDisk() throws Exception {
        Path file = Paths.get("records.data");
        TupleCodec codec = new TupleCodec(SCHEMA);
        DiskManager disk = DiskManager.create(file, 42, SCHEMA);
        try {
            check(disk.getPageCount() == 0 && Files.size(file) == StorageConstants.PAGE_SIZE, "Page zero is reserved");
            check(disk.getSchema().equals(SCHEMA) && disk.getFileId() == 42, "File identity and schema");
            rejects(IOException.class, () -> { try (DiskManager ignored = DiskManager.open(file)) { } });
            PageId first = disk.allocatePage();
            PageId second = disk.allocatePage();
            check(first.equals(new PageId(42, 1)) && second.equals(new PageId(42, 2)), "Sequential page allocation");
            check(disk.getPageCount() == 2 && Files.size(file) == 3L * StorageConstants.PAGE_SIZE, "Exact file extension");
            SlottedPage page = SlottedPage.fromBytes(first, disk.readPage(first));
            check(page.getLiveCount() == 0, "Allocation initializes a valid empty page");
            RecordId record = page.insert(codec.encode(new Tuple(1, 19.5, "écran", LocalDate.of(2026, 12, 31))));
            disk.writePage(first, page.toBytes());
            equalBytes(page.toBytes(), disk.readPage(first), "Written page matches cached-independent bytes");
            check(codec.decode(SlottedPage.fromBytes(first, disk.readPage(first)).read(record)).get(2).equals("écran"),
                    "Codec/page/disk integration without SQL");
            SlottedPage other = SlottedPage.fromBytes(second, disk.readPage(second));
            RecordId removed = other.insert(codec.encode(new Tuple(2, 4.0, "deleted", null)));
            other.insert(codec.encode(new Tuple(3, 5.25, "retained", LocalDate.ofEpochDay(0))));
            other.delete(removed);
            other.compact();
            disk.writePage(second, other.toBytes());
            disk.force();
            byte[] before = Files.readAllBytes(file);
            rejects(IllegalArgumentException.class, () -> disk.readPage(new PageId(99, 1)));
            rejects(IllegalArgumentException.class, () -> disk.readPage(new PageId(42, 0)));
            rejects(IllegalArgumentException.class, () -> disk.readPage(new PageId(42, 3)));
            rejects(IllegalArgumentException.class, () -> disk.writePage(first, new byte[12]));
            rejects(StorageFormatException.class, () -> disk.writePage(first, new byte[StorageConstants.PAGE_SIZE]));
            rejects(StorageFormatException.class, () -> disk.writePage(first, other.toBytes()));
            rejects(FileAlreadyExistsException.class, () -> DiskManager.create(file, 12, SCHEMA));
            equalBytes(before, Files.readAllBytes(file), "Invalid disk operations cannot modify or extend the file");
            try (DiskManager different = DiskManager.create(Paths.get("another.data"), 43, SCHEMA)) {
                PageId sameNumber = different.allocatePage();
                rejects(IllegalArgumentException.class, () -> different.writePage(first, page.toBytes()));
                check(sameNumber.getPageNumber() == first.getPageNumber(), "Different files have independent page sequences");
            }
        } finally {
            disk.close();
        }
        disk.close();
        rejects(IOException.class, () -> disk.allocatePage());
        rejects(IOException.class, () -> disk.readPage(new PageId(42, 1)));
        rejects(IOException.class, () -> disk.force());
        Files.write(Paths.get("records.expected"), Files.readAllBytes(file));
        rejects(NoSuchFileException.class, () -> DiskManager.open(Paths.get("missing.data")));
        check(!Files.exists(Paths.get("missing.data")), "Opening a missing file never creates it");
        char[] longName = new char[5000];
        Arrays.fill(longName, 'a');
        Schema oversized = new Schema(new Column(new String(longName), ColumnType.STRING));
        rejects(IllegalArgumentException.class, () -> DiskManager.create(Paths.get("oversized.data"), 5, oversized));
        check(!Files.exists(Paths.get("oversized.data")), "Oversized metadata rejected before file creation");
    }

    private static void testCorruptFiles() throws Exception {
        byte[] original = Files.readAllBytes(Paths.get("records.data"));
        int number = 0;
        for (int[] corruption : new int[][] {{0, 0}, {8, 2}, {12, 8192}, {16, -1}, {20, 0},
                {20, 4096}, {24, 1}, {28, 1}, {32, 0}, {36, 99}, {40, -1}}) {
            Path bad = Paths.get("invalid-header-" + number++ + ".data");
            Files.write(bad, withInt(original, corruption[0], corruption[1]));
            rejects(StorageFormatException.class, () -> DiskManager.open(bad));
            // A failed open must release its descriptor and lock.
            Files.write(bad, original);
            try (DiskManager repaired = DiskManager.open(bad)) {
                check(repaired.getPageCount() == 2, "Reopen after failed format validation");
            }
        }
        Path truncated = Paths.get("truncated.data");
        Files.write(truncated, Arrays.copyOf(original, original.length - 1));
        rejects(StorageFormatException.class, () -> DiskManager.open(truncated));
        Path text = Paths.get("legacy.data");
        byte[] legacy = "0#!#fictional text row#!#\n".getBytes("UTF-8");
        Files.write(text, legacy);
        rejects(StorageFormatException.class, () -> DiskManager.open(text));
        equalBytes(legacy, Files.readAllBytes(text), "Legacy files must not be converted or overwritten");

        Path corruptPage = Paths.get("invalid-page.data");
        Files.write(corruptPage, withInt(original, StorageConstants.PAGE_SIZE + 8, 123));
        try (DiskManager disk = DiskManager.open(corruptPage)) {
            byte[] destination = filled(StorageConstants.PAGE_SIZE, 37);
            rejects(StorageFormatException.class, () -> disk.readPage(new PageId(42, 1), destination));
            equalBytes(filled(StorageConstants.PAGE_SIZE, 37), destination, "Corrupt read leaves destination untouched");
            rejects(IllegalArgumentException.class, () -> disk.readPage(new PageId(42, 1), new byte[4]));
        }
        Path shortened = Paths.get("shortened-after-open.data");
        Files.write(shortened, original);
        try (DiskManager disk = DiskManager.open(shortened)) {
            try (FileChannel external = FileChannel.open(shortened, StandardOpenOption.WRITE)) {
                external.truncate(original.length - 1);
            }
            byte[] destination = filled(StorageConstants.PAGE_SIZE, 11);
            rejects(StorageFormatException.class, () -> disk.readPage(new PageId(42, 1), destination));
            equalBytes(filled(StorageConstants.PAGE_SIZE, 11), destination, "Truncated read leaves destination untouched");
        }
    }

    private static void testReopenedInSecondProcess() throws Exception {
        Path file = Paths.get("records.data");
        equalBytes(Files.readAllBytes(Paths.get("records.expected")), Files.readAllBytes(file), "Full-file persistence");
        try (DiskManager disk = DiskManager.open(file)) {
            check(disk.getFileId() == 42 && disk.getSchema().equals(SCHEMA), "Schema and identity restored without Java classes");
            check(disk.getPageCount() == 2, "Data page count restored");
            TupleCodec codec = new TupleCodec(disk.getSchema());
            SlottedPage first = SlottedPage.fromBytes(new PageId(42, 1), disk.readPage(new PageId(42, 1)));
            Tuple expected = new Tuple(1, 19.5, "écran", LocalDate.of(2026, 12, 31));
            check(codec.decode(first.read(new RecordId(first.getPageId(), 0))).equals(expected), "Persisted tuple values");
            SlottedPage second = SlottedPage.fromBytes(new PageId(42, 2), disk.readPage(new PageId(42, 2)));
            check(second.getLiveCount() == 1 && second.getSlotCount() == 2, "Persisted tombstone and slot ids");
            rejects(NoSuchElementException.class, () -> second.read(new RecordId(second.getPageId(), 0)));
            check(codec.decode(second.read(new RecordId(second.getPageId(), 1))).get(2).equals("retained"), "Persisted live row");
            check(disk.allocatePage().equals(new PageId(42, 3)), "Allocator resumes after reopening");
        }
        try (DiskManager disk = DiskManager.open(file)) {
            check(disk.getPageCount() == 3, "Normal close synchronizes newly allocated pages");
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("persist")) {
            testReopenedInSecondProcess();
            System.out.println("Storage persistence: " + checks + " checks passed in a second JVM");
            return;
        }
        testContracts();
        testCodec();
        testPages();
        testRandomPageOperations();
        testDisk();
        testCorruptFiles();
        System.out.println("Storage part 1: " + checks + " checks passed");
    }
}
