package net.accs.resourcepack.common;

import java.util.UUID;
import java.util.concurrent.CompletionStage;

/** Platform provider contract. Providers may query only the configured ACCS marker. */
public interface VerificationProvider {
    VerificationMethod method();
    CompletionStage<VerificationResult> verify(VerificationRequest request);

    record VerificationRequest(UUID playerId, UUID connectionId, String translationKey,
                               String requiredVersion, ConsentStatus consent) {
        public VerificationRequest {
            if (playerId == null || connectionId == null || consent == null)
                throw new IllegalArgumentException("Identity and consent are required");
            if (!ResourcePackConfigKeys.TRANSLATION_KEY.equals(translationKey))
                throw new IllegalArgumentException("Only the ACCS marker may be queried");
        }
    }
}
