package myobjects.storage;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.*;

/** Strict UTF-8: malformed strings must never silently lose characters. */
final class BinaryFormat {
    private BinaryFormat() { }

    static byte[] encodeUtf8(String value) {
        try {
            ByteBuffer buffer = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(value));
            byte[] result = new byte[buffer.remaining()];
            buffer.get(result);
            return result;
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("Malformed Unicode string", e);
        }
    }

    static String decodeUtf8(byte[] bytes) throws StorageFormatException {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new StorageFormatException("Malformed UTF-8 bytes", e);
        }
    }
}
