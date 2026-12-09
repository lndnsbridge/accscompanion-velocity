package net.accs.resourcepack.common;

import java.util.Objects;
import java.util.Optional;

public record VerificationResult(VerificationState state, VerificationMethod method,
                                Optional<String> returnedVersion, String reason) {
    public VerificationResult {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(method, "method");
        returnedVersion = Objects.requireNonNull(returnedVersion, "returnedVersion");
        reason = Objects.requireNonNullElse(reason, "");
        if (returnedVersion.map(String::length).orElse(0) > ResourcePackConfig.MAX_VERSION_LENGTH)
            throw new IllegalArgumentException("Returned version exceeds the safety limit");
    }

    public static VerificationResult verified(VerificationMethod method, String version) {
        return new VerificationResult(VerificationState.VERIFIED, method, Optional.of(version), "");
    }
}
