package dev.sifr.cairn.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class CanonicalJsonTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    private String canonical(String json) {
        return CanonicalJson.write(mapper.readTree(json));
    }

    @Test
    void objectKeysAreSorted() {
        assertThat(canonical("{\"b\":1,\"a\":2}")).isEqualTo("{\"a\":2,\"b\":1}");
    }

    @Test
    void nestedObjectsAreSortedRecursively() {
        assertThat(canonical("{\"z\":{\"y\":1,\"x\":2},\"a\":3}"))
                .isEqualTo("{\"a\":3,\"z\":{\"x\":2,\"y\":1}}");
    }

    @Test
    void arrayOrderIsPreserved() {
        assertThat(canonical("{\"a\":[3,1,2]}")).isEqualTo("{\"a\":[3,1,2]}");
    }

    @Test
    void numbersAreNormalised() {
        assertThat(canonical("{\"a\":1.50,\"b\":1e2,\"c\":-0.0,\"d\":7}"))
                .isEqualTo("{\"a\":1.5,\"b\":100,\"c\":0,\"d\":7}");
    }

    @Test
    void stringsAreEscaped() {
        assertThat(canonical("{\"a\":\"line\\nquote\\\"tab\\t\"}"))
                .isEqualTo("{\"a\":\"line\\nquote\\\"tab\\t\"}");
    }

    @Test
    void controlCharactersAreUnicodeEscaped() {
        assertThat(canonical("{\"a\":\"\\u0001\"}")).isEqualTo("{\"a\":\"\\u0001\"}");
    }

    @Test
    void nonAsciiTextIsPreserved() {
        assertThat(canonical("{\"a\":\"café → 日本\"}")).isEqualTo("{\"a\":\"café → 日本\"}");
    }

    @Test
    void writingIsIdempotent() {
        String once = canonical("{\"z\":[1,{\"b\":2,\"a\":1}],\"a\":\"x\"}");
        assertThat(CanonicalJson.write(mapper.readTree(once))).isEqualTo(once);
    }

    @Test
    void excessiveNestingIsRejected() {
        StringBuilder json = new StringBuilder();
        for (int i = 0; i < CanonicalJson.MAX_DEPTH + 2; i++) {
            json.append("{\"a\":");
        }
        json.append("1");
        for (int i = 0; i < CanonicalJson.MAX_DEPTH + 2; i++) {
            json.append('}');
        }
        JsonNode node = mapper.readTree(json.toString());
        assertThatThrownBy(() -> CanonicalJson.write(node)).isInstanceOf(IllegalArgumentException.class);
    }
}
