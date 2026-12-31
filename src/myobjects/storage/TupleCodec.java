package myobjects.storage;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Objects;

/** Schema-driven, big-endian encoding with a leading null bitmap (bit 1 = NULL). */
public final class TupleCodec {
    private final Schema schema;

    public TupleCodec(Schema schema) { this.schema = Objects.requireNonNull(schema, "schema"); }
    public Schema getSchema() { return schema; }

    /** Exact encoded byte count, including UTF-8 lengths and the null bitmap. */
    public int encodedSize(Tuple tuple) {
        Objects.requireNonNull(tuple, "tuple");
        if (tuple.size() != schema.size()) throw new IllegalArgumentException("Column count mismatch");
        long size = bitmapSize();
        for (int i = 0; i < schema.size(); i++) {
            Object value = tuple.get(i);
            if (value == null) continue;
            switch (schema.getColumn(i).getType()) {
                case INT:
                    requireType(value, Integer.class);
                    size += 4;
                    break;
                case DOUBLE:
                    requireType(value, Double.class);
                    size += 8;
                    break;
                case DATE:
                    requireType(value, LocalDate.class);
                    size += 8;
                    break;
                case STRING:
                    requireType(value, String.class);
                    size += 4L + BinaryFormat.encodeUtf8((String) value).length;
                    break;
                default: throw new IllegalArgumentException("Unsupported column type");
            }
            if (size > Integer.MAX_VALUE) throw new IllegalArgumentException("Tuple is too large");
        }
        return (int) size;
    }

    public byte[] encode(Tuple tuple) {
        ByteBuffer buffer = ByteBuffer.allocate(encodedSize(tuple)).order(StorageConstants.BYTE_ORDER);
        buffer.position(bitmapSize());
        for (int i = 0; i < schema.size(); i++) {
            Object value = tuple.get(i);
            if (value == null) {
                buffer.put(i / 8, (byte) (buffer.get(i / 8) | (1 << (i % 8))));
                continue;
            }
            switch (schema.getColumn(i).getType()) {
                case INT: buffer.putInt((Integer) value); break;
                case DOUBLE: buffer.putLong(Double.doubleToLongBits((Double) value)); break;
                case DATE: buffer.putLong(((LocalDate) value).toEpochDay()); break;
                case STRING:
                    byte[] bytes = BinaryFormat.encodeUtf8((String) value);
                    buffer.putInt(bytes.length).put(bytes);
                    break;
                default: throw new IllegalArgumentException("Unsupported column type");
            }
        }
        return buffer.array();
    }

    public Tuple decode(byte[] bytes) throws StorageFormatException {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length < bitmapSize()) throw new StorageFormatException("Truncated null bitmap");
        int usedBits = schema.size() % 8;
        if (usedBits != 0 && ((bytes[bitmapSize() - 1] & 0xff) >>> usedBits) != 0)
            throw new StorageFormatException("Nonzero unused null bitmap bits");
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(StorageConstants.BYTE_ORDER);
        buffer.position(bitmapSize());
        Object[] values = new Object[schema.size()];
        try {
            for (int i = 0; i < schema.size(); i++) {
                if ((bytes[i / 8] & (1 << (i % 8))) != 0) continue;
                switch (schema.getColumn(i).getType()) {
                    case INT: values[i] = buffer.getInt(); break;
                    case DOUBLE: values[i] = buffer.getDouble(); break;
                    case DATE: values[i] = LocalDate.ofEpochDay(buffer.getLong()); break;
                    case STRING:
                        int length = buffer.getInt();
                        if (length < 0 || length > buffer.remaining())
                            throw new StorageFormatException("Invalid UTF-8 string length");
                        byte[] stringBytes = new byte[length];
                        buffer.get(stringBytes);
                        values[i] = BinaryFormat.decodeUtf8(stringBytes);
                        break;
                    default: throw new StorageFormatException("Unsupported column type");
                }
            }
        } catch (BufferUnderflowException | DateTimeException e) {
            throw new StorageFormatException("Truncated or invalid tuple", e);
        }
        if (buffer.hasRemaining()) throw new StorageFormatException("Trailing tuple bytes");
        return new Tuple(values);
    }

    private int bitmapSize() { return (schema.size() + 7) / 8; }

    private void requireType(Object value, Class<?> type) {
        if (!type.isInstance(value)) throw new IllegalArgumentException("Value does not match schema type");
    }
}
