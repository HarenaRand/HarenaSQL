package myobjects.storage;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Page zero: signature, version, page size, file identity, and ordered schema. */
final class TableFileHeader {
    private static final long MAGIC = 0x484152454e413031L; // HARENA01
    private static final int HEADER_SIZE = 32;
    final int fileId;
    final Schema schema;

    TableFileHeader(int fileId, Schema schema) {
        if (fileId < 0) throw new IllegalArgumentException("Negative file id");
        this.fileId = fileId;
        this.schema = java.util.Objects.requireNonNull(schema, "schema");
    }

    byte[] encode() {
        ByteBuffer buffer = ByteBuffer.allocate(StorageConstants.PAGE_SIZE).order(StorageConstants.BYTE_ORDER);
        buffer.putLong(MAGIC).putInt(StorageConstants.FORMAT_VERSION)
                .putInt(StorageConstants.PAGE_SIZE).putInt(fileId);
        buffer.position(HEADER_SIZE);
        buffer.putInt(schema.size());
        for (Column column : schema.getColumns()) {
            byte[] name = BinaryFormat.encodeUtf8(column.getName());
            if (8L + name.length > buffer.remaining())
                throw new IllegalArgumentException("Schema does not fit in the file header");
            buffer.putInt(column.getType().getCode()).putInt(name.length).put(name);
        }
        buffer.putInt(20, buffer.position() - HEADER_SIZE);
        return buffer.array();
    }

    static TableFileHeader decode(byte[] bytes) throws StorageFormatException {
        if (bytes.length != StorageConstants.PAGE_SIZE) throw new StorageFormatException("Invalid file header size");
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(StorageConstants.BYTE_ORDER);
        if (buffer.getLong(0) != MAGIC || buffer.getInt(8) != StorageConstants.FORMAT_VERSION
                || buffer.getInt(12) != StorageConstants.PAGE_SIZE)
            throw new StorageFormatException("Unsupported table file format");
        int fileId = buffer.getInt(16);
        int schemaLength = buffer.getInt(20);
        if (fileId < 0 || schemaLength < 4 || schemaLength > bytes.length - HEADER_SIZE
                || buffer.getInt(24) != 0 || buffer.getInt(28) != 0)
            throw new StorageFormatException("Invalid table file metadata");
        int end = HEADER_SIZE + schemaLength;
        for (int i = end; i < bytes.length; i++)
            if (bytes[i] != 0) throw new StorageFormatException("Nonzero reserved file header bytes");
        buffer.position(HEADER_SIZE);
        buffer.limit(end);
        int count = buffer.getInt();
        if (count <= 0 || count > StorageConstants.MAX_COLUMNS)
            throw new StorageFormatException("Invalid schema column count");
        List<Column> columns = new ArrayList<Column>(count);
        for (int i = 0; i < count; i++) {
            if (buffer.remaining() < 8) throw new StorageFormatException("Truncated column metadata");
            ColumnType type = ColumnType.fromCode(buffer.getInt());
            int nameLength = buffer.getInt();
            if (nameLength <= 0 || nameLength > buffer.remaining())
                throw new StorageFormatException("Invalid column name length");
            byte[] name = new byte[nameLength];
            buffer.get(name);
            try {
                columns.add(new Column(BinaryFormat.decodeUtf8(name), type));
            } catch (IllegalArgumentException e) {
                throw new StorageFormatException("Invalid column definition", e);
            }
        }
        if (buffer.hasRemaining()) throw new StorageFormatException("Trailing schema bytes");
        try {
            return new TableFileHeader(fileId, new Schema(columns));
        } catch (IllegalArgumentException e) {
            throw new StorageFormatException("Invalid table schema", e);
        }
    }
}
