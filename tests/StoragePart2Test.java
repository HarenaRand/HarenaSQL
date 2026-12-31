import myobjects.storage.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

/** Targeted pool/heap tests. Wider endurance and crash testing belong to part 3. */
public class StoragePart2Test {
    private static int checks;
    private static final Schema SCHEMA = new Schema(new Column("id", ColumnType.INT),
            new Column("name", ColumnType.STRING), new Column("price", ColumnType.DOUBLE),
            new Column("added", ColumnType.DATE));
    private interface Action { void run() throws Exception; }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }

    private static void rejects(Class<? extends Throwable> type, Action action) throws Exception {
        try { action.run(); }
        catch (Exception e) {
            if (!type.isInstance(e)) throw new AssertionError("Expected " + type.getSimpleName(), e);
            checks++;
            return;
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    private static void sameBytes(byte[] a, byte[] b, String message) { check(Arrays.equals(a, b), message); }
    private static PageId page(int file, int number) { return new PageId(file, number); }
    private static String text(int length) { char[] chars = new char[length]; Arrays.fill(chars, 'x'); return new String(chars); }

    private static final class FaultyStore implements PageStore {
        final DiskManager disk;
        boolean failRead, failWrite, failForce, failAllocate, failClose;
        int readCalls, writeCalls, allocationCalls, forceCalls, closeCalls;

        FaultyStore(String name, int id, int pages) throws IOException {
            disk = DiskManager.create(Paths.get(name), id, SCHEMA);
            for (int i = 0; i < pages; i++) disk.allocatePage();
        }

        public int getFileId() { return disk.getFileId(); }
        public Schema getSchema() { return disk.getSchema(); }
        public int getPageCount() throws IOException { return disk.getPageCount(); }
        public PageId allocatePage() throws IOException {
            allocationCalls++;
            if (failAllocate) throw new IOException("Injected allocation failure");
            return disk.allocatePage();
        }
        public byte[] readPage(PageId id) throws IOException {
            readCalls++;
            if (failRead) throw new IOException("Injected read failure");
            return disk.readPage(id);
        }
        public void writePage(PageId id, byte[] bytes) throws IOException {
            writeCalls++;
            if (failWrite) throw new IOException("Injected write failure");
            disk.writePage(id, bytes);
        }
        public void force() throws IOException {
            forceCalls++;
            if (failForce) throw new IOException("Injected force failure");
            disk.force();
        }
        public void close() throws IOException {
            closeCalls++;
            disk.close();
            if (failClose) throw new IOException("Injected close failure");
        }
    }

    private static void noPins(BufferPoolManager pool, int fileId) throws IOException {
        for (int number = 1; number <= pool.getPageCount(fileId); number++)
            check(pool.getPinCount(page(fileId, number)) == 0, "No leaked pin after a heap operation");
        check(pool.getResidentPageCount() <= pool.getCapacity(), "Resident frame count is bounded");
    }

    private static void testPinsAndOwnership() throws Exception {
        rejects(IllegalArgumentException.class, () -> new BufferPoolManager(0));
        rejects(IllegalArgumentException.class, () -> new BufferPoolManager(-1));
        FaultyStore store = new FaultyStore("pins-part2.data", 10, 3);
        BufferPoolManager pool = new BufferPoolManager(2);
        try {
            pool.registerFile(store);
            rejects(IllegalArgumentException.class, () -> pool.registerFile(store));
            rejects(IllegalArgumentException.class, () -> pool.getSchema(999));
            rejects(IllegalArgumentException.class, () -> pool.fetchPage(page(10, 0)));
            PageHandle first = pool.fetchPage(page(10, 1));
            PageHandle duplicate = pool.fetchPage(page(10, 1));
            PageHandle second = pool.fetchPage(page(10, 2));
            check(pool.getPinCount(page(10, 1)) == 2, "Each handle owns one pin");
            check(store.readCalls == 2 && pool.getStats().getHits() == 1, "Cache hit performs no disk read");
            rejects(BufferPoolExhaustedException.class, () -> pool.fetchPage(page(10, 3)));
            rejects(BufferPoolExhaustedException.class, () -> pool.newPage(10));
            check(store.readCalls == 2 && store.allocationCalls == 0 && pool.getPageCount(10) == 3,
                    "Pinned exhaustion neither reads nor allocates a page");
            first.close();
            first.close();
            check(pool.getPinCount(page(10, 1)) == 1, "Handle close is idempotent and cannot unpin a different handle");
            rejects(IllegalStateException.class, () -> first.insert(new byte[] {1}));
            rejects(IllegalStateException.class, () -> first.toBytes());
            rejects(IllegalStateException.class, () -> pool.close());
            check(store.closeCalls == 0, "Pinned close refusal retains owned files");
            duplicate.close();
            try (PageHandle third = pool.fetchPage(page(10, 3))) {
                check(pool.isCached(page(10, 2)) && pool.getPinCount(page(10, 2)) == 1, "Clock never evicts pinned pages");
            }
            second.close();
            noPins(pool, 10);
        } finally { pool.close(); }
        check(store.closeCalls == 1, "Pool closes its owned store exactly once");
        pool.close();
        rejects(IOException.class, () -> pool.fetchPage(page(10, 1)));

        FaultyStore first = new FaultyStore("registry-a-part2.data", 20, 0);
        FaultyStore duplicate = new FaultyStore("registry-b-part2.data", 20, 0);
        FaultyStore other = new FaultyStore("registry-c-part2.data", 21, 0);
        try (BufferPoolManager shared = new BufferPoolManager(1)) {
            shared.registerFile(first);
            rejects(IllegalArgumentException.class, () -> shared.registerFile(duplicate));
            check(duplicate.closeCalls == 0 && duplicate.getPageCount() == 0, "Rejected store remains owned by caller");
            shared.registerFile(other);
            try (PageHandle a = shared.newPage(20)) { a.insert(new byte[] {20}); }
            try (PageHandle b = shared.newPage(21)) { b.insert(new byte[] {21}); }
            try (PageHandle a = shared.fetchPage(page(20, 1))) {
                sameBytes(a.read(new RecordId(page(20, 1), 0)), new byte[] {20}, "Shared registry distinguishes table ids");
            }
            try (PageHandle b = shared.fetchPage(page(21, 1))) {
                sameBytes(b.read(new RecordId(page(21, 1), 0)), new byte[] {21}, "Same page number in another file does not alias");
            }
            check(shared.getStats().getAllocations() == 2, "Allocation statistics");
        } finally { duplicate.close(); }
    }

    private static void testClockAndDirtyPages() throws Exception {
        FaultyStore store = new FaultyStore("clock-part2.data", 30, 3);
        try (BufferPoolManager pool = new BufferPoolManager(2)) {
            pool.registerFile(store);
            try (PageHandle ignored = pool.fetchPage(page(30, 1))) { }
            try (PageHandle ignored = pool.fetchPage(page(30, 2))) { }
            try (PageHandle ignored = pool.fetchPage(page(30, 3))) { }
            check(!pool.isCached(page(30, 1)) && pool.isCached(page(30, 2)) && pool.isCached(page(30, 3)),
                    "Clock grants one second chance before choosing a victim");
            check(pool.getStats().getReads() == 3 && pool.getStats().getEvictions() == 1
                    && pool.getStats().getWrites() == 0, "Clean eviction performs no write");
            try (PageHandle pinned = pool.fetchPage(page(30, 2))) {
                try (PageHandle ignored = pool.fetchPage(page(30, 1))) { }
                check(pool.isCached(page(30, 2)) && !pool.isCached(page(30, 3)), "Pinned frame survives a full Clock sweep");
                RecordId id = pinned.insert(new byte[] {1, 2, 3});
                check(pool.isDirty(page(30, 2)), "Successful mutation automatically marks dirty");
                pool.flushPage(page(30, 2));
                check(!pool.isDirty(page(30, 2)) && pool.getPinCount(page(30, 2)) == 1,
                        "Flush can synchronize a pinned page without releasing it");
                byte[] before = pinned.toBytes();
                byte[] returned = pinned.toBytes();
                returned[0] = 0;
                sameBytes(before, pinned.toBytes(), "Snapshot cannot mutate a cached frame");
                rejects(PageFullException.class, () -> pinned.update(id, new byte[4096]));
                sameBytes(before, pinned.toBytes(), "Rejected mutation keeps cached bytes unchanged");
                check(!pool.isDirty(page(30, 2)), "Rejected mutation does not mark a clean page dirty");
                pinned.update(id, new byte[] {4});
            }
            try (PageHandle ignored = pool.fetchPage(page(30, 3))) { }
            try (PageHandle ignored = pool.fetchPage(page(30, 1))) { }
            check(store.writeCalls >= 2, "Dirty eviction writes the victim before replacement");
            pool.flushAll();
        }
        try (DiskManager disk = DiskManager.open(Paths.get("clock-part2.data"))) {
            SlottedPage persisted = SlottedPage.fromBytes(page(30, 2), disk.readPage(page(30, 2)));
            sameBytes(persisted.read(new RecordId(page(30, 2), 0)), new byte[] {4}, "Dirty eviction survives reopening");
        }
    }

    private static void testIoFailures() throws Exception {
        FaultyStore store = new FaultyStore("failures-part2.data", 31, 2);
        try (BufferPoolManager pool = new BufferPoolManager(1)) {
            pool.registerFile(store);
            try (PageHandle first = pool.fetchPage(page(31, 1))) { first.insert(new byte[] {7}); }
            store.failRead = true;
            rejects(IOException.class, () -> pool.fetchPage(page(31, 2)));
            check(pool.isCached(page(31, 1)) && pool.isDirty(page(31, 1)) && !pool.isCached(page(31, 2)),
                    "Failed incoming read retains resident dirty data");
            store.failRead = false;
            store.failWrite = true;
            rejects(IOException.class, () -> pool.fetchPage(page(31, 2)));
            check(pool.isCached(page(31, 1)) && pool.isDirty(page(31, 1)) && !pool.isCached(page(31, 2)),
                    "Failed dirty eviction retains the old mapping and dirty bit");
            rejects(IOException.class, () -> pool.flushPage(page(31, 1)));
            check(pool.isDirty(page(31, 1)), "Failed flush write retains dirty state");
            store.failWrite = false;
            store.failForce = true;
            rejects(IOException.class, () -> pool.flushPage(page(31, 1)));
            check(pool.isDirty(page(31, 1)), "Failed synchronization retains dirty state");
            rejects(IOException.class, () -> pool.close());
            check(store.closeCalls == 0 && pool.isDirty(page(31, 1)), "Flush failure leaves pool open for retry");
            try (PageHandle first = pool.fetchPage(page(31, 1))) {
                sameBytes(first.read(new RecordId(page(31, 1), 0)), new byte[] {7}, "Failed close preserves access to cached data");
            }
            store.failForce = false;
            pool.flushAll();
            check(!pool.isDirty(page(31, 1)), "Successful retry clears dirty state");
            store.failAllocate = true;
            rejects(IOException.class, () -> pool.newPage(31));
            check(pool.getPageCount(31) == 2 && pool.isCached(page(31, 1)), "Allocation failure retains old frame");
            store.failAllocate = false;
            try (PageHandle newPage = pool.newPage(31)) {
                check(newPage.getPageId().equals(page(31, 3)), "Retry allocation resumes without a leaked page");
            }
            check(pool.getStats().getAllocations() == 1, "Failed allocations are not counted as successful");
        }

        FaultyStore a = new FaultyStore("close-a-part2.data", 32, 0);
        FaultyStore b = new FaultyStore("close-b-part2.data", 33, 0);
        BufferPoolManager pool = new BufferPoolManager(1);
        pool.registerFile(a);
        pool.registerFile(b);
        a.failClose = true;
        rejects(IOException.class, () -> pool.close());
        check(a.closeCalls == 1 && b.closeCalls == 1, "A close failure does not skip closing the remaining files");
        pool.close();
    }

    private static void verifyScan(HeapTable table, Map<RecordId, Tuple> expected) throws Exception {
        Set<RecordId> seen = new HashSet<RecordId>();
        try (HeapScan scan = table.scan()) {
            while (scan.hasNext()) {
                check(scan.hasNext(), "Repeated hasNext does not consume a record");
                StoredTuple row = scan.next();
                check(row.getTuple().equals(expected.get(row.getRecordId())), "Scanned tuple matches its physical address");
                check(seen.add(row.getRecordId()), "Scan emits each live address once");
            }
            rejects(NoSuchElementException.class, () -> scan.next());
        }
        check(seen.equals(expected.keySet()), "Scan visits all live rows and no tombstones");
    }

    private static void writeExpected(Map<RecordId, Tuple> expected) throws Exception {
        TupleCodec codec = new TupleCodec(SCHEMA);
        try (DataOutputStream output = new DataOutputStream(Files.newOutputStream(Paths.get("heap-part2.manifest")))) {
            output.writeInt(expected.size());
            for (Map.Entry<RecordId, Tuple> row : expected.entrySet()) {
                output.writeInt(row.getKey().getPageId().getPageNumber());
                output.writeInt(row.getKey().getSlotId());
                byte[] bytes = codec.encode(row.getValue());
                output.writeInt(bytes.length);
                output.write(bytes);
            }
        }
    }

    private static Map<RecordId, Tuple> readExpected() throws Exception {
        Map<RecordId, Tuple> expected = new LinkedHashMap<RecordId, Tuple>();
        TupleCodec codec = new TupleCodec(SCHEMA);
        try (DataInputStream input = new DataInputStream(Files.newInputStream(Paths.get("heap-part2.manifest")))) {
            int count = input.readInt();
            for (int i = 0; i < count; i++) {
                RecordId id = new RecordId(page(40, input.readInt()), input.readInt());
                byte[] bytes = new byte[input.readInt()];
                input.readFully(bytes);
                expected.put(id, codec.decode(bytes));
            }
        }
        return expected;
    }

    private static void testHeapTable() throws Exception {
        Map<RecordId, Tuple> expected = new LinkedHashMap<RecordId, Tuple>();
        RecordId[] ids = new RecordId[18];
        try (BufferPoolManager pool = new BufferPoolManager(2)) {
            pool.registerFile(DiskManager.create(Paths.get("heap-part2.data"), 40, SCHEMA));
            HeapTable table = new HeapTable(pool, 40);
            rejects(IllegalArgumentException.class, () -> new HeapTable(pool, 999));
            try (HeapScan scan = table.scan()) { check(!scan.hasNext(), "Scan of a new zero-page table"); }
            for (int i = 0; i < ids.length; i++) {
                Tuple tuple = new Tuple(i, "row-" + i + text(1100), i + 0.25, LocalDate.of(2026, 12, i + 1));
                ids[i] = table.insert(tuple);
                expected.put(ids[i], tuple);
                noPins(pool, 40);
            }
            check(table.getPageCount() > pool.getCapacity(), "Heap grows across more pages than the pool can hold");
            check(ids[0].getSlotId() == 0, "First physical record is real data, not a sentinel");
            for (Map.Entry<RecordId, Tuple> row : expected.entrySet())
                check(table.read(row.getKey()).equals(row.getValue()), "Random-address heap read");
            verifyScan(table, expected);
            noPins(pool, 40);
            int pagesBefore = table.getPageCount();
            Tuple original = table.read(ids[0]);
            rejects(IllegalArgumentException.class, () -> table.insert(new Tuple("wrong", "", 1.0, null)));
            rejects(PageFullException.class, () -> table.insert(new Tuple(100, text(5000), 1.0, null)));
            check(table.getPageCount() == pagesBefore && table.read(ids[0]).equals(original), "Invalid inserts allocate and change nothing");
            rejects(IllegalArgumentException.class, () -> table.read(new RecordId(page(41, 1), 0)));
            HeapScan invalidated = table.scan();
            check(invalidated.hasNext(), "Cursor is initialized lazily");
            HeapTable secondView = new HeapTable(pool, 40);
            Tuple replacement = new Tuple(0, "updated" + text(1150), 8.5, null);
            secondView.update(ids[0], replacement);
            expected.put(ids[0], replacement);
            rejects(ConcurrentModificationException.class, () -> invalidated.hasNext());
            rejects(ConcurrentModificationException.class, () -> invalidated.next());
            invalidated.close();
            invalidated.close();
            rejects(IllegalStateException.class, () -> invalidated.hasNext());
            check(table.read(ids[0]).equals(replacement), "In-page growth preserves the row address");
            byte[] before;
            try (PageHandle handle = pool.fetchPage(ids[0].getPageId())) { before = handle.toBytes(); }
            rejects(PageFullException.class, () -> table.update(ids[0], new Tuple(0, text(3500), 2.0, null)));
            try (PageHandle handle = pool.fetchPage(ids[0].getPageId())) {
                sameBytes(before, handle.toBytes(), "Rejected growing update leaves the entire page unchanged");
            }
            table.delete(ids[1]);
            expected.remove(ids[1]);
            rejects(NoSuchElementException.class, () -> table.read(ids[1]));
            rejects(NoSuchElementException.class, () -> table.delete(ids[1]));
            Tuple inserted = new Tuple(100, "reinserted" + text(1000), 12.5, LocalDate.ofEpochDay(-1));
            RecordId reusedSpace = table.insert(inserted);
            expected.put(reusedSpace, inserted);
            check(reusedSpace.getPageId().equals(ids[1].getPageId()) && reusedSpace.getSlotId() > ids[1].getSlotId(),
                    "Heap reuses fragmented page space, not deleted slot ids");
            check(table.getPageCount() == pagesBefore, "Free-space search avoids allocating an unnecessary page");
            Tuple withNulls = new Tuple(200, null, null, null);
            expected.put(table.insert(withNulls), withNulls);
            verifyScan(table, expected);
            noPins(pool, 40);
            pool.registerFile(DiskManager.create(Paths.get("empty-part2.data"), 41, SCHEMA));
            HeapTable other = new HeapTable(pool, 41);
            try (HeapScan scan = table.scan()) {
                check(scan.hasNext(), "Scan before another table changes");
                other.insert(new Tuple(1, "other", 1.0, null));
                check(scan.hasNext(), "Changes to another table do not invalidate this scan");
            }
            try (HeapScan early = table.scan()) { early.hasNext(); }
            noPins(pool, 40);
            pool.flushAll();
            check(pool.getStats().getEvictions() > 0 && pool.getStats().getWrites() > 0, "Heap uses dirty eviction through shared pool");
        }
        writeExpected(expected);
        Files.write(Paths.get("heap-part2.expected"), Files.readAllBytes(Paths.get("heap-part2.data")));
    }

    private static void testSingleFrameAndConcurrentWriters() throws Exception {
        try (BufferPoolManager pool = new BufferPoolManager(1)) {
            pool.registerFile(DiskManager.create(Paths.get("single-frame-part2.data"), 50, SCHEMA));
            HeapTable table = new HeapTable(pool, 50);
            for (int i = 0; i < 6; i++) table.insert(new Tuple(i, text(1800), 1.0, null));
            int count = 0;
            try (HeapScan scan = table.scan()) {
                while (scan.hasNext()) { scan.next(); count++; noPins(pool, 50); }
            }
            check(count == 6 && table.getPageCount() == 3, "A one-frame pool supports multi-page heap scans");
        }
        try (BufferPoolManager pool = new BufferPoolManager(1)) {
            pool.registerFile(DiskManager.create(Paths.get("writers-part2.data"), 51, SCHEMA));
            HeapTable first = new HeapTable(pool, 51);
            HeapTable second = new HeapTable(pool, 51);
            ExecutorService executor = Executors.newFixedThreadPool(2);
            try {
                Future<?> a = executor.submit(() -> {
                    try { for (int i = 0; i < 20; i++) first.insert(new Tuple(i, "a", 1.0, null)); }
                    catch (IOException e) { throw new RuntimeException(e); }
                });
                Future<?> b = executor.submit(() -> {
                    try { for (int i = 20; i < 40; i++) second.insert(new Tuple(i, "b", 1.0, null)); }
                    catch (IOException e) { throw new RuntimeException(e); }
                });
                a.get(10, TimeUnit.SECONDS);
                b.get(10, TimeUnit.SECONDS);
            } finally { executor.shutdownNow(); }
            Set<Integer> values = new HashSet<Integer>();
            try (HeapScan scan = first.scan()) {
                while (scan.hasNext()) check(values.add((Integer) scan.next().getTuple().get(0)), "Serialized writers do not lose or duplicate rows");
            }
            check(values.size() == 40, "Both heap views share the same serialization lock");
            noPins(pool, 51);
        }
    }

    private static void testPersistence() throws Exception {
        sameBytes(Files.readAllBytes(Paths.get("heap-part2.expected")), Files.readAllBytes(Paths.get("heap-part2.data")),
                "Normal pool close persists exact table bytes");
        Map<RecordId, Tuple> expected = readExpected();
        try (BufferPoolManager pool = new BufferPoolManager(1)) {
            pool.registerFile(DiskManager.open(Paths.get("heap-part2.data")));
            HeapTable table = new HeapTable(pool, 40);
            check(table.getSchema().equals(SCHEMA), "Schema restored for heap codec");
            verifyScan(table, expected);
            for (Map.Entry<RecordId, Tuple> row : expected.entrySet())
                check(table.read(row.getKey()).equals(row.getValue()), "Physical row ids survive pool close and reopen");
            noPins(pool, 40);
            RecordId added = table.insert(new Tuple(300, "after reopen", 3.0, null));
            table.update(added, new Tuple(300, "modified", 4.0, null));
            check(table.read(added).get(1).equals("modified"), "Heap remains writable after reopening");
            table.delete(added);
            verifyScan(table, expected);
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("persist")) {
            testPersistence();
            System.out.println("Storage part 2 persistence: " + checks + " checks passed in a second JVM");
            return;
        }
        testPinsAndOwnership();
        testClockAndDirtyPages();
        testIoFailures();
        testHeapTable();
        testSingleFrameAndConcurrentWriters();
        System.out.println("Storage part 2: " + checks + " checks passed");
    }
}
