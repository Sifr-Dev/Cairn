package dev.sifr.cairn.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ETagsTest {

    @Test
    void strongTagIsQuotedVersion() {
        assertThat(ETags.of(3)).isEqualTo("\"v3\"");
    }

    @Test
    void matchesExactTag() {
        assertThat(ETags.matches("\"v3\"", 3)).isTrue();
        assertThat(ETags.matches("\"v2\"", 3)).isFalse();
    }

    @Test
    void matchesWeakTagAndTagLists() {
        assertThat(ETags.matches("W/\"v3\"", 3)).isTrue();
        assertThat(ETags.matches("\"v1\", \"v3\"", 3)).isTrue();
    }

    @Test
    void starMatchesAnything() {
        assertThat(ETags.matches("*", 99)).isTrue();
    }

    @Test
    void missingHeaderNeverMatches() {
        assertThat(ETags.matches(null, 0)).isFalse();
    }

    @Test
    void parsesVersionAndRejectsMalformedHeader() {
        assertThat(ETags.parseVersion("\"v7\"")).isEqualTo(7L);
        assertThat(ETags.parseVersion("*")).isNull();
        assertThatThrownBy(() -> ETags.parseVersion("v7")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ETags.parseVersion("")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void foreignTagIsSyntacticallyValidButNotAttributable() {
        assertThat(ETags.parseVersion("\"abc\"")).isNull();
        assertThat(ETags.parseVersion("\"v3\", \"abc\"")).isEqualTo(3L);
    }
}
