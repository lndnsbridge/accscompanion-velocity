package net.accs.resourcepack.common;

import java.net.URI;
import java.util.Set;
import java.util.UUID;

public final class VerificationCoreTest {
    public static void main(String[] args) {
        testVersionAcceptanceAndClassification();
        testAutomaticMarkerCheckWithoutConsent();
        testConsentGate();
        testConsentRevocationRejectsLateResponse();
        testConnectionScopedResponses();
        testTimeoutFailsClosed();
        testInvalidationAndDisconnect();
        testInputValidation();
        testBackendMessageAuthentication();
        testMarkerCheckProtocol();
        testDisabledProviderFailsClosed();
        System.out.println("VerificationCoreTest: all assertions passed");
    }

    private static ResourcePackConfig config() {
        return new ResourcePackConfig(ResourcePackConfigKeys.TRANSLATION_KEY, "1.2.0", Set.of("1.1.5"),
                URI.create("https://example.invalid/pack.zip"), 5000, 2, true);
    }

    private static void testVersionAcceptanceAndClassification() {
        ResourcePackConfig c = config();
        check(c.accepts("1.2.0") && c.accepts("1.1.5") && !c.accepts("other"), "exact accepted versions");
        UUID player = UUID.randomUUID();
        ConnectionSession session = new ConnectionSession(player, "1.2.0");
        session.recordConsent(true);
        session.begin(VerificationMethod.TRANSLATION_MARKER);
        check(session.complete(session.connectionId(), VerificationResult.verified(
                VerificationMethod.TRANSLATION_MARKER, "1.1.0"), c), "current response completes");
        check(session.snapshot().state() == VerificationState.OUTDATED, "numeric older version classified outdated");
    }

    private static void testAutomaticMarkerCheckWithoutConsent() {
        ResourcePackConfig automatic = new ResourcePackConfig(ResourcePackConfigKeys.TRANSLATION_KEY,
                "1.2.0", Set.of(), null, 5000, 1, false);
        ConnectionSession session = new ConnectionSession(UUID.randomUUID(), "1.2.0");
        session.begin(VerificationMethod.TRANSLATION_MARKER, automatic.requireConsent());
        check(session.complete(session.connectionId(), VerificationResult.verified(
                VerificationMethod.TRANSLATION_MARKER, "1.2.0"), automatic),
                "automatic check accepts marker response without a consent prompt");
        check(session.snapshot().state() == VerificationState.VERIFIED,
                "matching automatic marker response verifies compatibility");
    }

    private static void testConsentGate() {
        ConnectionSession session = new ConnectionSession(UUID.randomUUID(), "1.2.0");
        session.askConsent();
        boolean denied = false;
        try { session.begin(VerificationMethod.TRANSLATION_MARKER); }
        catch (IllegalStateException expected) { denied = true; }
        check(denied, "verification cannot start without consent");
        session.recordConsent(false);
        check(session.snapshot().state() == VerificationState.INCONCLUSIVE, "decline is inconclusive");
    }

    private static void testConsentRevocationRejectsLateResponse() {
        ResourcePackConfig config = config();
        ConnectionSession session = new ConnectionSession(UUID.randomUUID(), "1.2.0");
        session.recordConsent(true);
        session.begin(VerificationMethod.TRANSLATION_MARKER);
        session.recordConsent(false);
        check(!session.complete(session.connectionId(), VerificationResult.verified(
                VerificationMethod.TRANSLATION_MARKER, "1.2.0"), config),
                "revoked consent invalidates an outstanding marker response");
        check(session.snapshot().state() == VerificationState.INCONCLUSIVE,
                "revoked request does not change state");
    }

    private static void testConnectionScopedResponses() {
        UUID player = UUID.randomUUID();
        SessionRegistry registry = new SessionRegistry();
        ConnectionSession old = registry.connect(player, "1.2.0");
        old.recordConsent(true);
        old.begin(VerificationMethod.VANILLA_RESOURCE_PACK);
        ConnectionSession current = registry.connect(player, "1.2.0");
        current.recordConsent(true);
        current.begin(VerificationMethod.VANILLA_RESOURCE_PACK);
        check(!registry.complete(player, old.connectionId(), VerificationResult.verified(
                VerificationMethod.VANILLA_RESOURCE_PACK, "1.2.0"), config()), "old connection response rejected");
        check(registry.complete(player, current.connectionId(), VerificationResult.verified(
                VerificationMethod.VANILLA_RESOURCE_PACK, "1.2.0"), config()), "current connection response accepted");
        check(registry.isVerified(player, "1.2.0"), "verified current session grants access");
        check(!registry.isVerified(player, "1.3.0"), "version mismatch fails closed");
    }

    private static void testTimeoutFailsClosed() {
        ResourcePackConfig config = config();
        SessionRegistry registry = new SessionRegistry();
        UUID player = UUID.randomUUID();
        ConnectionSession session = registry.connect(player, config.requiredVersion());
        session.begin(VerificationMethod.VANILLA_RESOURCE_PACK);
        check(registry.complete(player, session.connectionId(), new VerificationResult(
                VerificationState.TIMEOUT, VerificationMethod.VANILLA_RESOURCE_PACK,
                java.util.Optional.empty(), "test timeout"), config), "timeout response recorded");
        check(session.snapshot().state() == VerificationState.TIMEOUT, "timeout remains distinct");
        check(!registry.isVerified(player, config.requiredVersion()), "timeout cannot grant access");
    }

    private static void testInvalidationAndDisconnect() {
        SessionRegistry registry = new SessionRegistry();
        UUID player = UUID.randomUUID();
        ConnectionSession session = registry.connect(player, "1.2.0");
        session.recordConsent(true);
        session.begin(VerificationMethod.VANILLA_RESOURCE_PACK);
        registry.complete(player, session.connectionId(), VerificationResult.verified(
                VerificationMethod.VANILLA_RESOURCE_PACK, "1.2.0"), config());
        session.invalidate("1.3.0");
        check(!registry.isVerified(player, "1.3.0"), "required version invalidates old success");
        registry.disconnect(player);
        check(registry.get(player) == null, "disconnect clears session");
    }

    private static void testInputValidation() {
        boolean rejectedKey = false;
        try {
            new VerificationProvider.VerificationRequest(UUID.randomUUID(), UUID.randomUUID(),
                    "other.mod.key", "1.2.0", ConsentStatus.ACCEPTED);
        } catch (IllegalArgumentException expected) { rejectedKey = true; }
        check(rejectedKey, "only ACCS translation marker allowed");
        boolean rejectedUrl = false;
        try {
            new ResourcePackConfig(ResourcePackConfigKeys.TRANSLATION_KEY, "1", Set.of(),
                    URI.create("http://example.invalid/pack.zip"), 1000, 1, true);
        } catch (IllegalArgumentException expected) { rejectedUrl = true; }
        check(rejectedUrl, "download requires HTTPS");
    }

    private static void testBackendMessageAuthentication() {
        String secret = "replace-this-with-32-or-more-random-characters";
        UUID player = UUID.randomUUID();
        UUID connection = UUID.randomUUID();
        byte[] payload = BackendStatusProtocol.encodeStatus(new BackendStatusProtocol.Status(
                player, connection, "1.2.0", VerificationState.VERIFIED), secret);
        BackendStatusProtocol.Decoded decoded = BackendStatusProtocol.decode(payload, secret);
        check(decoded instanceof BackendStatusProtocol.Status s && s.playerId().equals(player)
                && s.connectionId().equals(connection) && s.state() == VerificationState.VERIFIED,
                "authenticated status round trips");
        payload[4] ^= 1;
        boolean tamperRejected = false;
        try { BackendStatusProtocol.decode(payload, secret); }
        catch (IllegalArgumentException expected) { tamperRejected = true; }
        check(tamperRejected, "tampered backend message rejected");
    }

    private static void testDisabledProviderFailsClosed() {
        ResourcePackConfig config = config();
        ConnectionSession session = new ConnectionSession(UUID.randomUUID(), config.requiredVersion());
        session.recordConsent(true);
        session.begin(VerificationMethod.TRANSLATION_MARKER);
        VerificationProvider provider = new UnavailableTranslationProvider();
        VerificationResult result = provider.verify(new VerificationProvider.VerificationRequest(
                session.playerId(), session.connectionId(), config.translationKey(), config.requiredVersion(),
                session.snapshot().consent())).toCompletableFuture().join();
        check(result.state() == VerificationState.INCONCLUSIVE, "disabled translation provider fails closed");
        check(session.complete(session.connectionId(), result, config), "inconclusive result is recorded");
        check(session.snapshot().state() == VerificationState.INCONCLUSIVE,
                "unavailable is not mislabeled as missing");
    }

    private static void testMarkerCheckProtocol() {
        UUID requestId = UUID.randomUUID();
        MarkerCheckProtocol.Message request = MarkerCheckProtocol.decode(MarkerCheckProtocol.request(requestId));
        check(request.kind() == MarkerCheckProtocol.REQUEST && request.requestId().equals(requestId)
                && request.value().isEmpty(), "marker request round-trip");
        MarkerCheckProtocol.Message response = MarkerCheckProtocol.decode(
                MarkerCheckProtocol.response(requestId, "1.2.0"));
        check(response.kind() == MarkerCheckProtocol.RESPONSE && response.requestId().equals(requestId)
                && response.value().equals("1.2.0"), "marker response round-trip");
        boolean rejected = false;
        try { MarkerCheckProtocol.decode(new byte[]{1, 2, 0}); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "malformed marker messages are rejected");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
