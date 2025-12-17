package dev.sifr.cairn.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Trust-layer enforcement.
 *
 * <ul>
 *   <li>{@link Mode#STRICT} (default) accepts only v2 hybrid envelopes for new
 *       appends. Unsigned or legacy appends are rejected.</li>
 *   <li>{@link Mode#LEGACY} is an explicit migration window. It still records and
 *       verifies v2 envelopes when present, but permits v1 envelopes so existing
 *       producers can be drained. Legacy rows are always reported as
 *       {@code LEGACY_UNVERIFIED} and can never make a cairn {@code TRUSTED}.</li>
 * </ul>
 */
@ConfigurationProperties("cairn.trust")
public record TrustProperties(Mode mode, boolean requireCheckpointForTrusted) {

    public enum Mode {
        STRICT,
        LEGACY
    }

    public TrustProperties {
        mode = mode == null ? Mode.STRICT : mode;
    }

    public boolean strict() {
        return mode == Mode.STRICT;
    }
}
