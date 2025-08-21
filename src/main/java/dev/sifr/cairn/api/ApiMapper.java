package dev.sifr.cairn.api;

import dev.sifr.cairn.api.dto.AttestationResponse;
import dev.sifr.cairn.domain.Signature;
import dev.sifr.cairn.persistence.Attestation;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Converts stored chain material back to API documents. Payloads are echoed as the
 * exact canonical JSON that was hashed, so clients can recompute the digest
 * themselves.
 */
@Component
public class ApiMapper {

    private final JsonMapper mapper;

    public ApiMapper(JsonMapper mapper) {
        this.mapper = mapper;
    }

    public AttestationResponse attestation(Attestation attestation) {
        return new AttestationResponse(
                attestation.getSequence(),
                attestation.getKind(),
                attestation.getBuilder(),
                readTree(attestation.getPayloadJson()),
                attestation.getPayloadDigest(),
                readTree(attestation.getSignaturesJson()),
                attestation.getSignatureCount(),
                attestation.getNote(),
                attestation.getPrevHash(),
                attestation.getEntryHash(),
                attestation.getCreatedBy(),
                attestation.getCreatedAt());
    }

    public List<Signature> toSignatures(List<dev.sifr.cairn.api.dto.SignatureRequest> requests) {
        if (requests == null) {
            return List.of();
        }
        return requests.stream()
                .map(request -> new Signature(request.keyId(), request.algorithm(), request.value()))
                .toList();
    }

    private JsonNode readTree(String json) {
        try {
            return mapper.readTree(json);
        } catch (RuntimeException e) {
            throw new IllegalStateException("stored chain material is not valid JSON", e);
        }
    }
}
