package net.accs.resourcepack.common;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Fail-closed placeholder until a consent-respecting, privacy-compatible provider exists. */
public final class UnavailableTranslationProvider implements VerificationProvider {
    @Override public VerificationMethod method() { return VerificationMethod.TRANSLATION_MARKER; }

    @Override
    public CompletionStage<VerificationResult> verify(VerificationRequest request) {
        if (request.consent() != ConsentStatus.ACCEPTED)
            return CompletableFuture.completedFuture(new VerificationResult(VerificationState.INCONCLUSIVE,
                    method(), Optional.empty(), "Explicit consent was not granted"));
        return CompletableFuture.completedFuture(new VerificationResult(VerificationState.INCONCLUSIVE,
                method(), Optional.empty(), "No privacy-compatible translation provider is enabled"));
    }
}
