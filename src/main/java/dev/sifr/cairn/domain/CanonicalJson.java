package dev.sifr.cairn.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * Deterministic JSON serialiser used to produce the exact bytes that are hashed
 * and stored in the append-only chain.
 *
 * <p>Rules (a deliberately small subset of RFC 8785 / JCS):
 * <ul>
 *   <li>object members are written in ascending code-point order of their names</li>
 *   <li>no insignificant whitespace</li>
 *   <li>integral numbers are written in plain decimal form, other numbers are
 *       normalised through {@link java.math.BigDecimal#stripTrailingZeros()}</li>
 *   <li>strings use the minimum JSON escaping required by RFC 8259</li>
 * </ul>
 *
 * <p>The output is idempotent: {@code write(parse(write(x))) == write(x)}. That
 * property is what makes the stored chain reproducible after a database round trip.
 */
public final class CanonicalJson {

    public static final int MAX_DEPTH = 32;

    private CanonicalJson() {
    }

    public static String write(JsonNode node) {
        StringBuilder out = new StringBuilder(256);
        write(node, out, 0);
        return out.toString();
    }

    /** JSON string literal, including the surrounding quotes. */
    public static String quote(String value) {
        StringBuilder out = new StringBuilder(value.length() + 2);
        writeString(value, out);
        return out.toString();
    }

    private static void write(JsonNode node, StringBuilder out, int depth) {
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("JSON nesting deeper than " + MAX_DEPTH + " levels");
        }
        if (node == null || node.isNull() || node.isMissingNode()) {
            out.append("null");
            return;
        }
        if (node.isObject()) {
            out.append('{');
            List<Map.Entry<String, JsonNode>> members = new ArrayList<>(node.properties());
            members.sort(Map.Entry.comparingByKey());
            for (int i = 0; i < members.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                writeString(members.get(i).getKey(), out);
                out.append(':');
                write(members.get(i).getValue(), out, depth + 1);
            }
            out.append('}');
            return;
        }
        if (node.isArray()) {
            out.append('[');
            boolean first = true;
            for (JsonNode element : node.values()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                write(element, out, depth + 1);
            }
            out.append(']');
            return;
        }
        if (node.isString()) {
            writeString(node.stringValue(), out);
            return;
        }
        if (node.isBoolean()) {
            out.append(node.booleanValue());
            return;
        }
        if (node.isNumber()) {
            writeNumber(node, out);
            return;
        }
        throw new IllegalArgumentException("Unsupported JSON node type: " + node.getClass().getName());
    }

    private static void writeNumber(JsonNode node, StringBuilder out) {
        if (node.isIntegralNumber()) {
            out.append(node.bigIntegerValue());
            return;
        }
        java.math.BigDecimal value = node.decimalValue();
        if (value.signum() == 0) {
            out.append('0');
            return;
        }
        out.append(value.stripTrailingZeros().toPlainString());
    }

    private static void writeString(String value, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
