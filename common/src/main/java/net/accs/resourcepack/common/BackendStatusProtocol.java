package net.accs.resourcepack.common;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/** Small authenticated backend-to-proxy protocol. The shared secret must be configured out of band. */
public final class BackendStatusProtocol {
    private static final int VERSION = 1;
    private static final int CONNECTION = 1;
    private static final int STATUS = 2;
    private static final int MAC_BYTES = 32;
    private static final int MAX_MESSAGE_BYTES = 256;

    public static byte[] encodeConnection(UUID playerId, UUID connectionId, String secret) {
        return encode(CONNECTION, playerId, connectionId, "", "", secret);
    }

    public static byte[] encodeStatus(Status status, String secret) {
        return encode(STATUS, status.playerId(), status.connectionId(), status.requiredVersion(),
                status.state().name(), secret);
    }

    public static Decoded decode(byte[] data, String secret) {
        if (data == null || data.length < 2 + 32 + MAC_BYTES || data.length > MAX_MESSAGE_BYTES)
            throw new IllegalArgumentException("Invalid backend message size");
        if (secret == null || secret.length() < 32)
            throw new IllegalArgumentException("Backend shared secret must contain at least 32 characters");
        byte[] content = java.util.Arrays.copyOf(data, data.length - MAC_BYTES);
        byte[] providedMac = java.util.Arrays.copyOfRange(data, data.length - MAC_BYTES, data.length);
        if (!MessageDigest.isEqual(providedMac, mac(content, secret)))
            throw new IllegalArgumentException("Backend message authentication failed");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(content))) {
            int version = in.readUnsignedByte();
            int type = in.readUnsignedByte();
            if (version != VERSION) throw new IllegalArgumentException("Unsupported protocol version");
            UUID player = new UUID(in.readLong(), in.readLong());
            UUID connection = new UUID(in.readLong(), in.readLong());
            String required = in.readUTF();
            String state = in.readUTF();
            if (in.available() != 0) throw new IllegalArgumentException("Trailing backend message data");
            if (type == CONNECTION && required.isEmpty() && state.isEmpty())
                return new Connection(player, connection);
            if (type == STATUS && required.length() <= ResourcePackConfig.MAX_VERSION_LENGTH)
                return new Status(player, connection, required, VerificationState.valueOf(state));
            throw new IllegalArgumentException("Invalid backend message type or fields");
        } catch (java.io.IOException | IllegalArgumentException exception) {
            throw new IllegalArgumentException("Malformed backend message", exception);
        }
    }

    private static byte[] encode(int type, UUID player, UUID connection, String required, String state, String secret) {
        if (secret == null || secret.length() < 32)
            throw new IllegalArgumentException("Backend shared secret must contain at least 32 characters");
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                out.writeByte(VERSION);
                out.writeByte(type);
                out.writeLong(player.getMostSignificantBits());
                out.writeLong(player.getLeastSignificantBits());
                out.writeLong(connection.getMostSignificantBits());
                out.writeLong(connection.getLeastSignificantBits());
                out.writeUTF(required);
                out.writeUTF(state);
            }
            byte[] content = bytes.toByteArray();
            ByteArrayOutputStream result = new ByteArrayOutputStream(content.length + MAC_BYTES);
            result.write(content);
            result.write(mac(content, secret));
            if (result.size() > MAX_MESSAGE_BYTES) throw new IllegalArgumentException("Backend message too large");
            return result.toByteArray();
        } catch (java.io.IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static byte[] mac(byte[] content, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(content);
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public sealed interface Decoded permits Connection, Status { }
    public record Connection(UUID playerId, UUID connectionId) implements Decoded { }
    public record Status(UUID playerId, UUID connectionId, String requiredVersion,
                         VerificationState state) implements Decoded { }
    private BackendStatusProtocol() { }
}
