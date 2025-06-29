package dev.sifr.cairn.domain;

/**
 * Entity-tag helpers. A cairn's ETag is derived from its JPA version counter:
 * every state change increments the counter, so the tag is a strong validator
 * for the representation.
 */
public final class ETags {

    private ETags() {
    }

    /** Strong ETag for a cairn at the given version, e.g. {@code "v3"}. */
    public static String of(long version) {
        return "\"v" + version + "\"";
    }

    /**
     * Extracts the version encoded in an If-Match/If-None-Match value.
     *
     * @return the version, or {@code null} if the header contains {@code *} or no
     *         value that can be attributed to this representation
     * @throws IllegalArgumentException if the header is present but not a valid ETag list
     */
    public static Long parseVersion(String headerValue) {
        if (headerValue == null) {
            return null;
        }
        String value = headerValue.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("empty entity tag");
        }
        if (value.equals("*")) {
            return null;
        }
        Long found = null;
        for (String candidate : value.split(",")) {
            String tag = candidate.trim();
            if (tag.startsWith("W/")) {
                tag = tag.substring(2).trim();
            }
            if (tag.length() < 4 || tag.charAt(0) != '"' || tag.charAt(tag.length() - 1) != '"') {
                throw new IllegalArgumentException("not an entity tag: " + candidate);
            }
            String inner = tag.substring(1, tag.length() - 1);
            if (!inner.startsWith("v") || inner.length() == 1) {
                // An ETag that cannot be one of ours can never match, but the header
                // syntax itself is still valid.
                continue;
            }
            try {
                found = Long.parseLong(inner.substring(1));
            } catch (NumberFormatException e) {
                continue;
            }
        }
        return found;
    }

    /** True if the given header value names this exact representation. */
    public static boolean matches(String headerValue, long version) {
        if (headerValue == null) {
            return false;
        }
        String value = headerValue.trim();
        if (value.equals("*")) {
            return true;
        }
        for (String candidate : value.split(",")) {
            String tag = candidate.trim();
            if (tag.startsWith("W/")) {
                tag = tag.substring(2).trim();
            }
            if (tag.equals(of(version))) {
                return true;
            }
        }
        return false;
    }
}
