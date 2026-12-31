package myobjects.storage;

import java.nio.ByteOrder;

/** Constants shared by version 1 of the binary storage format. */
public final class StorageConstants {
    public static final int PAGE_SIZE = 4096;
    public static final int FORMAT_VERSION = 1;
    public static final int INVALID_PAGE_ID = -1;
    public static final int MAX_COLUMNS = 256;
    public static final ByteOrder BYTE_ORDER = ByteOrder.BIG_ENDIAN;

    private StorageConstants() { }
}
