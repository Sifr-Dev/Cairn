package dev.sifr.cairn.api;

import dev.sifr.cairn.api.dto.AttestationResponse;
import dev.sifr.cairn.api.dto.SignatureRequest;
import dev.sifr.cairn.domain.AttestationTrust;
import dev.sifr.cairn.domain.Signature;
import dev.sifr.cairn.domain.SignatureEnvelope;
import dev.sifr.cairn.persistence.Attestation;
import dev.sifr.cairn.service.SignatureTrustService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Converts stored chain material back to API documents. Payloads are echoed as the
 * exact canonical JSON that was hashed, so clients can recompute the digest
 * themselves. Signature state is computed against the current key registry, so a
 * later revocation is visible without rewriting the append-only row.
 */
@Component
public class ApiMapper {

    private final JsonMapper mapper;
    private final SignatureTrustService trust;

    public ApiMapper(JsonMapper mapper, SignatureTrustService trust) {
        this.mapper = mapper;
        this.trust = trust;
    }

    public AttestationResponse attestation(Attestation attestation) {
        AttestationTrust trustInfo = trust.evaluateAttestation(attestation.getCairn(), attestation);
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
                attestation.getCreatedAt(),
                trustInfo.state().name(),
                trustInfo.failures());
    }

    /**
     * Maps request envelopes. Version 2 is the trusted form; version 1 is accepted
     * here and rejected later by the service in strict mode, so the error is a
     * domain decision rather than a JSON parsing accident.
     */
    public List<SignatureEnvelope> toEnvelopes(List<SignatureRequest> requests) {
        if (requests == null) {
            return List.of();
        }
        List<SignatureEnvelope> envelopes = new ArrayList<>(requests.size());
        for (SignatureRequest request : requests) {
            if (request.version() != null) {
                if (request.version() != SignatureEnvelope.HYBRID_VERSION) {
                    throw new IllegalArgumentException("unsupported signature envelope version");
                }
                if (request.suite() == null || request.payloadDigest() == null
                        || request.mlDsa() == null || request.ed25519() == null) {
                    throw new IllegalArgumentException(
                            "version 2 requires suite, payloadDigest, mlDsa and ed25519");
                }
                envelopes.add(SignatureEnvelope.hybrid(request.keyId(), request.payloadDigest(),
                        request.mlDsa(), request.ed25519()));
            } else {
                if (request.algorithm() == null || request.value() == null) {
                    throw new IllegalArgumentException(
                            "legacy envelopes require algorithm and value; new statements use version 2");
                }
                envelopes.add(SignatureEnvelope.legacy(new Signature(request.keyId(),
                        request.algorithm(), request.value())));
            }
        }
        return List.copyOf(envelopes);
    }

    private JsonNode readTree(String json) {
        try {
            return mapper.readTree(json);
        } catch (RuntimeException e) {
            throw new IllegalStateException("stored chain material is not valid JSON", e);
        }
    }
}
