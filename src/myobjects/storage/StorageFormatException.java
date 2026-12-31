package myobjects.storage;

import java.io.IOException;

/** Invalid, truncated, or unsupported binary storage contents. */
public final class StorageFormatException extends IOException {
    public StorageFormatException(String message) { super(message); }
    public StorageFormatException(String message, Throwable cause) { super(message, cause); }
}
