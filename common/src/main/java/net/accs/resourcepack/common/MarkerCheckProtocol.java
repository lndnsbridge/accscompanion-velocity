package net.accs.resourcepack.common;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Strict, bounded wire format for an explicitly requested marker check. */
public final class MarkerCheckProtocol {
    public static final int REQUEST = 1;
    public static final int RESPONSE = 2;
    public static final int MAX_BYTES = 512;
    private static final int VERSION = 1;

    public static byte[] request(UUID requestId) { return encode(new Message(REQUEST, requestId, "")); }
    public static byte[] response(UUID requestId, String value) {
        if (value == null || value.getBytes(StandardCharsets.UTF_8).length > 128)
            throw new IllegalArgumentException("Marker value is too long");
        return encode(new Message(RESPONSE, requestId, value));
    }

    public static Message decode(byte[] bytes) {
        if (bytes == null || bytes.length < 19 || bytes.length > MAX_BYTES)
            throw new IllegalArgumentException("Invalid marker-check message size");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readUnsignedByte() != VERSION) throw new IllegalArgumentException("Unsupported marker-check version");
            int kind = in.readUnsignedByte();
            UUID requestId = new UUID(in.readLong(), in.readLong());
            int size = in.readUnsignedShort();
            if (size > 128 || size != in.available()) throw new IllegalArgumentException("Invalid marker value size");
            byte[] value = in.readNBytes(size);
            String decoded = new String(value, StandardCharsets.UTF_8);
            if (kind == REQUEST && !decoded.isEmpty() || kind != REQUEST && kind != RESPONSE)
                throw new IllegalArgumentException("Invalid marker-check message fields");
            return new Message(kind, requestId, decoded);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Malformed marker-check message", exception);
        }
    }

    private static byte[] encode(Message message) {
        try {
            byte[] value = message.value().getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                out.writeByte(VERSION); out.writeByte(message.kind());
                out.writeLong(message.requestId().getMostSignificantBits());
                out.writeLong(message.requestId().getLeastSignificantBits());
                out.writeShort(value.length); out.write(value);
            }
            if (bytes.size() > MAX_BYTES) throw new IllegalArgumentException("Marker-check message too large");
            return bytes.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public record Message(int kind, UUID requestId, String value) { }
    private MarkerCheckProtocol() { }
}
