package myobjects.storage;

/** Explicit on-disk codes: enum ordering is not part of the file format. */
public enum ColumnType {
    INT(1), DOUBLE(2), STRING(3), DATE(4);

    private final int code;

    ColumnType(int code) { this.code = code; }
    public int getCode() { return code; }

    public static ColumnType fromCode(int code) throws StorageFormatException {
        for (ColumnType type : values()) if (type.code == code) return type;
        throw new StorageFormatException("Unknown column type code: " + code);
    }
}
