package dev.sifr.cairn.api.dto;

import java.util.List;

public record CairnDetailResponse(CairnResponse cairn, List<AttestationResponse> attestations) {
}
