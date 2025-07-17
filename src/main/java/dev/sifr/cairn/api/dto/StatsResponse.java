package dev.sifr.cairn.api.dto;

import java.util.Map;

public record StatsResponse(long cairns, long attestations, Map<String, Long> byStatus, String chainVersion) {
}
