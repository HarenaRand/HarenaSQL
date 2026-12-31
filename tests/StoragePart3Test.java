import myobjects.storage.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Reproducible integration/endurance checks, isolated in temporary directories. */
public class StoragePart3Test {
    private static long checks;
    private static final int[] FILE_IDS = {100, 101, 102};
    private static final int ROUNDS = 4;
    private static final int OPERATIONS = 320;
    private static final Schema SIMPLE = new Schema(new Column("id", ColumnType.INT),
            new Column("name", ColumnType.STRING));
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

    private static void sameBytes(byte[] expected, byte[] actual, String message) {
        check(Arrays.equals(expected, actual), message);
    }

    private static PageId page(int fileId, int number) { return new PageId(fileId, number); }
    private static Path dataFile(int fileId) { return Paths.get("table-" + fileId + ".data"); }
    private static Path referenceFile(int fileId) { return Paths.get("table-" + fileId + ".expected"); }
    private static String text(int length) { char[] chars = new char[length]; Arrays.fill(chars, 'x'); return new String(chars); }

    private static Schema schema(int fileId) {
        if (fileId == 101) return SIMPLE;
        List<Column> columns = new ArrayList<Column>(SIMPLE.getColumns());
        columns.add(new Column("price", ColumnType.DOUBLE));
        columns.add(new Column("added", ColumnType.DATE));
        if (fileId == 102) columns.add(new Column("note", ColumnType.STRING));
        return new Schema(columns);
    }

    /** All children are bounded in time and use a deliberately small Java heap. */
    private static void child(Path directory, int expectedExit, String... arguments) throws Exception {
        List<String> command = new ArrayList<String>();
        command.add(Paths.get(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-Xmx64m");
        command.add("-Dfile.encoding=UTF-8");
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.add(StoragePart3Test.class.getName());
        Collections.addAll(command, arguments);
        Path log = directory.toAbsolutePath().resolve("child.log");
        Process process = new ProcessBuilder(command).directory(directory.toFile())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            if (!process.waitFor(45, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
                throw new AssertionError("Storage child exceeded its time limit: " + Arrays.toString(arguments));
            }
            check(process.exitValue() == expectedExit, "Child failed " + Arrays.toString(arguments) + ":\n"
                    + new String(Files.readAllBytes(log), "UTF-8"));
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private static void testFileLocks() throws Exception {
        Path file = Paths.get("lock-part3.data").toAbsolutePath();
        try (DiskManager owner = DiskManager.create(file, 500, SIMPLE)) {
            child(Paths.get("."), 0, "probe-lock", file.toString());
            rejects(IOException.class, () -> { try (DiskManager ignored = DiskManager.open(file)) { } });
            child(Paths.get("."), 0, "probe-lock", file.toString());
            Path symlink = Paths.get("lock-symlink-part3.data").toAbsolutePath();
            Path hardlink = Paths.get("lock-hardlink-part3.data").toAbsolutePath();
            Files.createSymbolicLink(symlink, file);
            Files.createLink(hardlink, file);
            rejects(IOException.class, () -> { try (DiskManager ignored = DiskManager.open(symlink)) { } });
            child(Paths.get("."), 0, "probe-lock", file.toString());
            rejects(IOException.class, () -> { try (DiskManager ignored = DiskManager.open(hardlink)) { } });
            child(Paths.get("."), 0, "probe-lock", file.toString());
            owner.allocatePage();
        }
        child(Paths.get("."), 0, "probe-open", file.toString());
        try (DiskManager reopened = DiskManager.open(Paths.get("lock-symlink-part3.data"))) {
            check(reopened.getPageCount() == 1, "Canonical-path lock registration released on close");
        }
        try (DiskManager reopened = DiskManager.open(Paths.get("lock-hardlink-part3.data"))) {
            check(reopened.getFileId() == 500, "Hard-link file remains usable after lock release");
        }
    }

    private static final class FaultStore implements PageStore {
        final DiskManager disk;
        boolean partialWrite, invalidRead, failForce, failClose;
        int forces, closes;

        FaultStore(String path, int fileId, int pages) throws IOException {
            disk = DiskManager.create(Paths.get(path), fileId, SIMPLE);
            for (int i = 0; i < pages; i++) disk.allocatePage();
        }
        public int getFileId() { return disk.getFileId(); }
        public Schema getSchema() { return disk.getSchema(); }
        public int getPageCount() throws IOException { return disk.getPageCount(); }
        public PageId allocatePage() throws IOException { return disk.allocatePage(); }
        public byte[] readPage(PageId id) throws IOException {
            byte[] bytes = disk.readPage(id);
            return invalidRead ? Arrays.copyOf(bytes, bytes.length / 2) : bytes;
        }
        public void writePage(PageId id, byte[] bytes) throws IOException {
            if (partialWrite) {
                // Advisory file locks do not prevent this test's deliberate raw write.
                try (FileChannel channel = FileChannel.open(disk.getPath(), StandardOpenOption.WRITE)) {
                    ByteBuffer half = ByteBuffer.wrap(bytes, 0, StorageConstants.PAGE_SIZE / 2);
                    long offset = (long) id.getPageNumber() * StorageConstants.PAGE_SIZE;
                    while (half.hasRemaining()) {
                        int written = channel.write(half, offset);
                        if (written <= 0) throw new IOException("No progress in partial-write injection");
                        offset += written;
                    }
                }
                throw new IOException("Injected failure after physically writing half a page");
            }
            disk.writePage(id, bytes);
        }
        public void force() throws IOException {
            forces++;
            if (failForce) throw new IOException("Injected synchronization failure");
            disk.force();
        }
        public void close() throws IOException {
            closes++;
            disk.close();
            if (failClose) throw new IOException("Injected close failure");
        }
    }

    private static void testPartialWriteAndGlobalFlush() throws Exception {
        FaultStore source = new FaultStore("partial-part3.data", 510, 2);
        byte[] expected;
        try (BufferPoolManager pool = new BufferPoolManager(1)) {
            pool.registerFile(source);
            RecordId id;
            try (PageHandle handle = pool.fetchPage(page(510, 1))) {
                id = handle.insert(new byte[3000]);
            }
            pool.flushAll();
            try (PageHandle handle = pool.fetchPage(page(510, 1))) {
                byte[] replacement = new byte[3000];
                Arrays.fill(replacement, (byte) 91);
                handle.update(id, replacement);
                expected = handle.toBytes();
            }
            source.invalidRead = true;
            rejects(StorageFormatException.class, () -> pool.fetchPage(page(510, 2)));
            check(pool.isCached(page(510, 1)) && pool.isDirty(page(510, 1)), "Invalid incoming bytes preserve the dirty frame");
            source.invalidRead = false;
            source.partialWrite = true;
            rejects(IOException.class, () -> pool.fetchPage(page(510, 2)));
            check(pool.isCached(page(510, 1)) && pool.isDirty(page(510, 1)) && !pool.isCached(page(510, 2)),
                    "Partial victim write must not install the incoming page");
            try (PageHandle handle = pool.fetchPage(page(510, 1))) {
                sameBytes(expected, handle.toBytes(), "Partial disk write cannot alter cached source bytes");
            }
            check(!Arrays.equals(expected, Arrays.copyOfRange(Files.readAllBytes(Paths.get("partial-part3.data")),
                    StorageConstants.PAGE_SIZE, 2 * StorageConstants.PAGE_SIZE)), "Injection really leaves mixed disk bytes");
            source.partialWrite = false;
            pool.flushAll();
            check(!pool.isDirty(page(510, 1)), "Full retry repairs the page before clearing dirty state");
        }
        try (DiskManager disk = DiskManager.open(Paths.get("partial-part3.data"))) {
            sameBytes(expected, disk.readPage(page(510, 1)), "Retried full write restores exact persisted page");
        }

        FaultStore first = new FaultStore("global-a-part3.data", 511, 0);
        FaultStore last = new FaultStore("global-b-part3.data", 512, 0);
        try (BufferPoolManager pool = new BufferPoolManager(2)) {
            pool.registerFile(first);
            pool.registerFile(last);
            try (PageHandle handle = pool.newPage(511)) { handle.insert(new byte[] {11}); }
            try (PageHandle handle = pool.newPage(512)) { handle.insert(new byte[] {12}); }
            last.failForce = true;
            rejects(IOException.class, () -> pool.flushAll());
            check(pool.isDirty(page(511, 1)) && pool.isDirty(page(512, 1)), "A later file sync failure retains all dirty flags");
            last.failForce = false;
            pool.flushAll();
            check(!pool.isDirty(page(511, 1)) && !pool.isDirty(page(512, 1)), "Multi-file flush retry succeeds");
        }

        FaultStore evicted = new FaultStore("evicted-a-part3.data", 513, 0);
        FaultStore resident = new FaultStore("evicted-b-part3.data", 514, 0);
        try (BufferPoolManager pool = new BufferPoolManager(1)) {
            pool.registerFile(evicted);
            pool.registerFile(resident);
            try (PageHandle handle = pool.newPage(513)) { handle.insert(new byte[] {13}); }
            try (PageHandle ignored = pool.newPage(514)) { }
            check(!pool.isCached(page(513, 1)), "Modified file has no remaining resident frame");
            evicted.failForce = true;
            rejects(IOException.class, () -> pool.close());
            check(evicted.closes == 0 && resident.closes == 0, "Failed force of an evicted file preserves all stores for retry");
            evicted.failForce = false;
            pool.flushAll();
            check(evicted.forces >= 2, "Global force retries even without a dirty resident frame");
        }

        BufferPoolManager closing = new BufferPoolManager(1);
        List<FaultStore> closingStores = new ArrayList<FaultStore>();
        for (int i = 0; i < 3; i++) {
            FaultStore store = new FaultStore("closing-" + i + "-part3.data", 520 + i, 0);
            store.failClose = true;
            closing.registerFile(store);
            closingStores.add(store);
        }
        try {
            closing.close();
            throw new AssertionError("Expected aggregated close failures");
        } catch (IOException e) {
            check(e.getSuppressed().length == 2, "Close preserves secondary failures as suppressed exceptions");
        }
        for (FaultStore store : closingStores) check(store.closes == 1, "Every store gets a close attempt");
        closing.close();
    }

    private static final class Model {
        int nextKey;
        final Map<RecordId, Tuple> rows = new LinkedHashMap<RecordId, Tuple>();
        final List<RecordId> deleted = new ArrayList<RecordId>();
    }

    private static Tuple randomTuple(int fileId, int key, Random random, boolean oversizeAllowed) {
        int[] sizes = oversizeAllowed ? new int[] {0, 20, 100, 350, 900, 1800, 3000, 5000}
                : new int[] {600, 1100, 1800};
        String value = "été-日本語-" + key + text(sizes[random.nextInt(sizes.length)]);
        if (oversizeAllowed && random.nextInt(10) == 0) value = null;
        if (fileId == 101) return new Tuple(key, value);
        Double price = random.nextInt(8) == 0 ? null : random.nextInt(10000) / 4.0;
        LocalDate added = random.nextInt(7) == 0 ? null : LocalDate.ofEpochDay(random.nextInt(60000) - 30000);
        if (fileId == 102) return new Tuple(key, value, price, added, random.nextBoolean() ? null : "null\n#!#");
        return new Tuple(key, value, price, added);
    }

    private static RecordId choose(Model model, Random random) {
        return new ArrayList<RecordId>(model.rows.keySet()).get(random.nextInt(model.rows.size()));
    }

    private static void verifyTable(HeapTable table, Model model) throws Exception {
        Set<RecordId> seen = new HashSet<RecordId>();
        try (HeapScan scan = table.scan()) {
            while (scan.hasNext()) {
                StoredTuple row = scan.next();
                check(seen.add(row.getRecordId()), "No duplicate physical row in scan");
                check(row.getTuple().equals(model.rows.get(row.getRecordId())), "Tuple differs from independent workload model");
            }
        }
        check(seen.equals(model.rows.keySet()), "Scanned row set differs from model");
    }

    private static void verifyBounds(BufferPoolManager pool) throws Exception {
        check(pool.getResidentPageCount() <= pool.getCapacity(), "Resident cache exceeded capacity");
        for (int fileId : FILE_IDS)
            for (int number = 1; number <= pool.getPageCount(fileId); number++)
                check(pool.getPinCount(page(fileId, number)) == 0, "Workload leaked a page pin");
    }

    private static void saveModels(Map<Integer, Model> models) throws Exception {
        try (DataOutputStream output = new DataOutputStream(Files.newOutputStream(Paths.get("models.bin")))) {
            for (int fileId : FILE_IDS) {
                Model model = models.get(fileId);
                TupleCodec codec = new TupleCodec(schema(fileId));
                output.writeInt(model.nextKey);
                output.writeInt(model.rows.size());
                for (Map.Entry<RecordId, Tuple> entry : model.rows.entrySet()) {
                    output.writeInt(entry.getKey().getPageId().getPageNumber());
                    output.writeInt(entry.getKey().getSlotId());
                    byte[] bytes = codec.encode(entry.getValue());
                    output.writeInt(bytes.length);
                    output.write(bytes);
                }
                output.writeInt(model.deleted.size());
                for (RecordId id : model.deleted) {
                    output.writeInt(id.getPageId().getPageNumber());
                    output.writeInt(id.getSlotId());
                }
            }
        }
    }

    private static Map<Integer, Model> loadModels() throws Exception {
        Map<Integer, Model> models = new LinkedHashMap<Integer, Model>();
        try (DataInputStream input = new DataInputStream(Files.newInputStream(Paths.get("models.bin")))) {
            for (int fileId : FILE_IDS) {
                Model model = new Model();
                TupleCodec codec = new TupleCodec(schema(fileId));
                model.nextKey = input.readInt();
                int count = input.readInt();
                for (int i = 0; i < count; i++) {
                    RecordId id = new RecordId(page(fileId, input.readInt()), input.readInt());
                    byte[] bytes = new byte[input.readInt()];
                    input.readFully(bytes);
                    model.rows.put(id, codec.decode(bytes));
                }
                int deleted = input.readInt();
                for (int i = 0; i < deleted; i++)
                    model.deleted.add(new RecordId(page(fileId, input.readInt()), input.readInt()));
                models.put(fileId, model);
            }
            check(input.read() == -1, "Unexpected reference manifest contents");
        }
        return models;
    }

    private static void saveResult(BufferPoolManager pool) throws Exception {
        try (DataOutputStream output = new DataOutputStream(Files.newOutputStream(Paths.get("result.bin")))) {
            output.writeLong(checks);
            output.writeLong(pool.getStats().getEvictions());
            output.writeLong(pool.getStats().getWrites());
        }
    }

    private static void workload(int capacity, int round, boolean verifyOnly) throws Exception {
        boolean existing = round > 0 || verifyOnly;
        Map<Integer, Model> models = existing ? loadModels() : new LinkedHashMap<Integer, Model>();
        Random random = new Random(20261231L + capacity * 1000L + round);
        BufferPoolManager pool = new BufferPoolManager(capacity);
        try {
            Map<Integer, HeapTable> tables = new LinkedHashMap<Integer, HeapTable>();
            for (int fileId : FILE_IDS) {
                if (existing) sameBytes(Files.readAllBytes(referenceFile(fileId)), Files.readAllBytes(dataFile(fileId)),
                        "Persisted file bytes differ across worker JVMs");
                DiskManager disk = existing ? DiskManager.open(dataFile(fileId))
                        : DiskManager.create(dataFile(fileId), fileId, schema(fileId));
                pool.registerFile(disk);
                check(pool.getSchema(fileId).equals(schema(fileId)), "Schema restored with the right file identity");
                tables.put(fileId, new HeapTable(pool, fileId));
                if (!existing) models.put(fileId, new Model());
                else verifyTable(tables.get(fileId), models.get(fileId));
            }
            if (!verifyOnly) {
                if (!existing) {
                    for (int fileId : FILE_IDS) {
                        Model model = models.get(fileId);
                        for (int i = 0; i < 24; i++) {
                            Tuple tuple = randomTuple(fileId, model.nextKey++, random, false);
                            model.rows.put(tables.get(fileId).insert(tuple), tuple);
                        }
                    }
                }
                for (int operation = 0; operation < OPERATIONS; operation++) {
                    int fileId = FILE_IDS[random.nextInt(FILE_IDS.length)];
                    HeapTable table = tables.get(fileId);
                    Model model = models.get(fileId);
                    int choice = random.nextInt(100);
                    if (choice < 30 || model.rows.isEmpty()) {
                        Tuple tuple = randomTuple(fileId, model.nextKey++, random, true);
                        int pagesBefore = table.getPageCount();
                        try { model.rows.put(table.insert(tuple), tuple); }
                        catch (PageFullException e) {
                            check(new TupleCodec(schema(fileId)).encodedSize(tuple) > SlottedPage.MAX_RECORD_SIZE,
                                    "A fitting insert must allocate another page rather than fail");
                            check(table.getPageCount() == pagesBefore, "Oversized insert allocated a page");
                        }
                    } else if (choice < 50) {
                        RecordId id = choose(model, random);
                        Tuple tuple = randomTuple(fileId, (Integer) model.rows.get(id).get(0), random, true);
                        byte[] before;
                        try (PageHandle handle = pool.fetchPage(id.getPageId())) { before = handle.toBytes(); }
                        try { table.update(id, tuple); model.rows.put(id, tuple); }
                        catch (PageFullException e) {
                            try (PageHandle handle = pool.fetchPage(id.getPageId())) {
                                sameBytes(before, handle.toBytes(), "Rejected update changed a page during mixed workload");
                            }
                        }
                    } else if (choice < 65) {
                        RecordId id = choose(model, random);
                        table.delete(id);
                        model.rows.remove(id);
                        model.deleted.add(id);
                    } else if (choice < 85) {
                        RecordId id = choose(model, random);
                        check(table.read(id).equals(model.rows.get(id)), "Point read differs from workload model");
                    } else if (choice < 95) verifyTable(table, model);
                    else pool.flushAll();
                    if (!model.deleted.isEmpty() && operation % 17 == 0) {
                        RecordId deleted = model.deleted.get(random.nextInt(model.deleted.size()));
                        rejects(NoSuchElementException.class, () -> table.read(deleted));
                    }
                    if (operation % 16 == 0) verifyBounds(pool);
                }
            }
            for (int fileId : FILE_IDS) {
                verifyTable(tables.get(fileId), models.get(fileId));
                check(tables.get(fileId).getPageCount() > capacity, "Fixture does not exercise eviction");
                for (RecordId deleted : models.get(fileId).deleted)
                    rejects(NoSuchElementException.class, () -> tables.get(fileId).read(deleted));
            }
            verifyBounds(pool);
            check(pool.getStats().getEvictions() > 0, "Expected repeated Clock evictions");
            pool.flushAll();
            if (!verifyOnly) {
                saveModels(models);
                for (int fileId : FILE_IDS) Files.write(referenceFile(fileId), Files.readAllBytes(dataFile(fileId)));
            }
            saveResult(pool);
            if (!verifyOnly && round % 2 == 1) {
                // Deliberately skip close, but only AFTER the explicit durability point.
                Runtime.getRuntime().halt(0);
            }
        } finally { pool.close(); }
    }

    private static void testRepeatedWorkloads() throws Exception {
        long evictions = 0, writes = 0;
        for (int capacity : new int[] {1, 2, 3}) {
            Path directory = Paths.get("capacity-" + capacity);
            Files.createDirectory(directory);
            for (int round = 0; round < ROUNDS; round++) {
                child(directory, 0, "worker", Integer.toString(capacity), Integer.toString(round));
                try (DataInputStream result = new DataInputStream(Files.newInputStream(directory.resolve("result.bin")))) {
                    checks += result.readLong();
                    evictions += result.readLong();
                    writes += result.readLong();
                }
            }
            child(directory, 0, "verify", Integer.toString(capacity));
            try (DataInputStream result = new DataInputStream(Files.newInputStream(directory.resolve("result.bin")))) {
                checks += result.readLong();
                evictions += result.readLong();
                writes += result.readLong();
            }
            System.out.println("Storage endurance: capacity=" + capacity + ", 4 worker cycles + final reopen passed");
        }
        System.out.println("Storage endurance totals: " + evictions + " evictions, " + writes + " successful page writes");
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            if (args[0].equals("probe-lock")) {
                try (DiskManager ignored = DiskManager.open(Paths.get(args[1]))) {
                    System.err.println("Opened a file that should still be locked by its original owner");
                    System.exit(3);
                } catch (IOException e) { return; }
            } else if (args[0].equals("probe-open")) {
                try (DiskManager ignored = DiskManager.open(Paths.get(args[1]))) { return; }
            } else if (args[0].equals("worker")) {
                workload(Integer.parseInt(args[1]), Integer.parseInt(args[2]), false);
                return;
            } else if (args[0].equals("verify")) {
                workload(Integer.parseInt(args[1]), ROUNDS, true);
                return;
            } else if (!args[0].equals("locks")) throw new IllegalArgumentException("Unknown test mode");
        }
        testFileLocks();
        if (args.length > 0) { System.out.println("Storage lock checks: " + checks + " passed"); return; }
        testPartialWriteAndGlobalFlush();
        testRepeatedWorkloads();
        System.out.println("Storage part 3: " + checks + " checks passed");
    }
}
