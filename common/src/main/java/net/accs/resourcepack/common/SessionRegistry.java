package net.accs.resourcepack.common;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class SessionRegistry {
    private final ConcurrentMap<UUID, ConnectionSession> sessions = new ConcurrentHashMap<>();

    public ConnectionSession connect(UUID playerId, String requiredVersion) {
        ConnectionSession session = new ConnectionSession(playerId, requiredVersion);
        sessions.put(playerId, session);
        return session;
    }
    public ConnectionSession get(UUID playerId) { return sessions.get(playerId); }
    public ConnectionSession disconnect(UUID playerId) { return sessions.remove(playerId); }
    public boolean isVerified(UUID playerId, String requiredVersion) {
        ConnectionSession session = sessions.get(playerId);
        if (session == null) return false;
        ConnectionSession.Snapshot s = session.snapshot();
        return s.state() == VerificationState.VERIFIED && s.requiredVersion().equals(requiredVersion);
    }
    public boolean complete(UUID playerId, UUID connectionId, VerificationResult result, ResourcePackConfig config) {
        ConnectionSession current = sessions.get(playerId);
        return current != null && current.complete(connectionId, result, config);
    }
    public void invalidateAll(String requiredVersion) {
        sessions.values().forEach(s -> s.invalidate(requiredVersion));
    }
}
