package net.accs.resourcepack.common;

import java.net.URI;
import java.util.LinkedHashSet;
import java.util.Set;

public record ResourcePackConfig(String translationKey, String requiredVersion, Set<String> acceptedVersions,
                                URI downloadUri, int timeoutMillis, int maxRetries, boolean requireConsent) {
    public static final int MAX_VERSION_LENGTH = 64;
    public static final int MAX_KEY_LENGTH = 128;

    public ResourcePackConfig {
        translationKey = translationKey == null ? "" : translationKey.trim();
        requiredVersion = validateVersion(requiredVersion, "requiredVersion");
        if (!ResourcePackConfigKeys.TRANSLATION_KEY.equals(translationKey)
                || translationKey.length() > MAX_KEY_LENGTH
                || !translationKey.matches("[a-z0-9_.-]+"))
            throw new IllegalArgumentException("Only the configured ACCS translation key is supported");
        LinkedHashSet<String> versions = new LinkedHashSet<>();
        for (String version : acceptedVersions == null ? Set.<String>of() : acceptedVersions)
            versions.add(validateVersion(version, "acceptedVersion"));
        acceptedVersions = Set.copyOf(versions);
        if (timeoutMillis < 250 || timeoutMillis > 60_000)
            throw new IllegalArgumentException("timeoutMillis must be 250..60000");
        if (maxRetries < 0 || maxRetries > 5)
            throw new IllegalArgumentException("maxRetries must be 0..5");
        if (downloadUri != null && !isAllowedDownloadUri(downloadUri))
            throw new IllegalArgumentException("downloadUri must use HTTPS, except for loopback development URLs");
    }

    public boolean accepts(String version) {
        return requiredVersion.equals(version) || acceptedVersions.contains(version);
    }

    public static boolean isVersionOlder(String candidate, String required) {
        if (candidate == null || required == null) return false;
        String[] a = candidate.split("\\.");
        String[] b = required.split("\\.");
        if (a.length > 4 || b.length > 4 || a.length == 0 || b.length == 0) return false;
        try {
            for (String part : a) if (!part.matches("0|[1-9][0-9]*")) return false;
            for (String part : b) if (!part.matches("0|[1-9][0-9]*")) return false;
            int count = Math.max(a.length, b.length);
            for (int i = 0; i < count; i++) {
                long av = i < a.length ? Long.parseLong(a[i]) : 0;
                long bv = i < b.length ? Long.parseLong(b[i]) : 0;
                if (av != bv) return av < bv;
            }
        } catch (NumberFormatException ignored) { return false; }
        return false;
    }

    public static String validatePublishedVersion(String value) { return validateVersion(value, "publishedVersion"); }

    private static boolean isAllowedDownloadUri(URI uri) {
        if (uri.getHost() == null) return false;
        if ("https".equalsIgnoreCase(uri.getScheme())) return true;
        return "http".equalsIgnoreCase(uri.getScheme())
                && ("127.0.0.1".equals(uri.getHost()) || "localhost".equalsIgnoreCase(uri.getHost()));
    }

    private static String validateVersion(String value, String field) {
        if (value == null) throw new IllegalArgumentException(field + " is required");
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_VERSION_LENGTH
                || trimmed.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException(field + " must be 1..64 printable characters");
        return trimmed;
    }
}
