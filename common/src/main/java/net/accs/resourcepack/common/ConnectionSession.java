package net.accs.resourcepack.common;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;

/** In-memory verification data scoped to one player's current connection. */
public final class ConnectionSession {
    private final UUID playerId;
    private final UUID connectionId = UUID.randomUUID();
    private final AtomicReference<Snapshot> state;

    public ConnectionSession(UUID playerId, String requiredVersion) {
        this.playerId = playerId;
        this.state = new AtomicReference<>(new Snapshot(VerificationState.UNVERIFIED,
                ConsentStatus.NOT_ASKED, requiredVersion, Optional.empty(), Optional.empty(), Instant.now()));
    }

    public UUID playerId() { return playerId; }
    public UUID connectionId() { return connectionId; }
    public Snapshot snapshot() { return state.get(); }
    public Snapshot askConsent() { return update(old -> new Snapshot(VerificationState.AWAITING_CONSENT,
            old.consent, old.requiredVersion, old.returnedVersion, old.method, Instant.now())); }
    public Snapshot recordConsent(boolean accepted) { return update(old -> new Snapshot(
            accepted ? VerificationState.UNVERIFIED : VerificationState.INCONCLUSIVE,
            accepted ? ConsentStatus.ACCEPTED : ConsentStatus.DECLINED, old.requiredVersion,
            Optional.empty(), Optional.empty(), Instant.now())); }

    public Snapshot begin(VerificationMethod method) {
        return begin(method, true);
    }

    public Snapshot begin(VerificationMethod method, boolean requireConsent) {
        return update(old -> {
            if (requireConsent && method == VerificationMethod.TRANSLATION_MARKER
                    && old.consent != ConsentStatus.ACCEPTED)
                throw new IllegalStateException("Explicit consent is required before verification");
            if (old.state == VerificationState.PENDING)
                throw new IllegalStateException("Verification is already pending");
            return new Snapshot(VerificationState.PENDING, old.consent, old.requiredVersion,
                    Optional.empty(), Optional.of(method), Instant.now());
        });
    }

    public boolean complete(UUID responseConnectionId, VerificationResult result, ResourcePackConfig config) {
        if (!connectionId.equals(responseConnectionId)) return false;
        while (true) {
            Snapshot old = state.get();
            if (old.state != VerificationState.PENDING || old.method.orElse(null) != result.method()) return false;
            if (config.requireConsent() && result.method() == VerificationMethod.TRANSLATION_MARKER
                    && old.consent != ConsentStatus.ACCEPTED) return false;
            VerificationState classified = result.state();
            if (classified == VerificationState.VERIFIED) {
                String returned = result.returnedVersion().orElse("");
                classified = config.accepts(returned) ? VerificationState.VERIFIED
                        : ResourcePackConfig.isVersionOlder(returned, config.requiredVersion())
                        ? VerificationState.OUTDATED : VerificationState.VERSION_MISMATCH;
            }
            Snapshot next = new Snapshot(classified, old.consent, old.requiredVersion,
                    result.returnedVersion(), Optional.of(result.method()), Instant.now());
            if (state.compareAndSet(old, next)) return true;
        }
    }

    public Snapshot invalidate(String newRequiredVersion) { return update(old -> new Snapshot(
            VerificationState.UNVERIFIED, old.consent, newRequiredVersion,
            Optional.empty(), Optional.empty(), Instant.now())); }

    private Snapshot update(UnaryOperator<Snapshot> operation) { return state.updateAndGet(operation); }

    public record Snapshot(VerificationState state, ConsentStatus consent, String requiredVersion,
                           Optional<String> returnedVersion, Optional<VerificationMethod> method,
                           Instant updatedAt) { }
}
