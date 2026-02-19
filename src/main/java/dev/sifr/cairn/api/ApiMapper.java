package dev.sifr.cairn.api;

import dev.sifr.cairn.api.dto.AttestationResponse;
import dev.sifr.cairn.api.dto.SignatureRequest;
import dev.sifr.cairn.domain.AttestationTrust;
import dev.sifr.cairn.domain.Signature;
import dev.sifr.cairn.domain.SignatureCheck;
import dev.sifr.cairn.domain.SignatureEnvelope;
import dev.sifr.cairn.domain.SignatureSuite;
import dev.sifr.cairn.persistence.Attestation;
import dev.sifr.cairn.service.InvalidSignatureException;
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
                if (request.suite() == null || request.payloadDigest() == null) {
                    throw new IllegalArgumentException("version 2 requires suite and payloadDigest");
                }
                // The declared suite is part of what the client asserts. Dropping it
                // would store a statement that names an algorithm this build does not
                // implement as if it were a verified hybrid statement.
                SignatureSuite suite = SignatureSuite.fromWire(request.suite())
                        .orElseThrow(() -> new InvalidSignatureException(
                                SignatureCheck.Status.UNKNOWN_ALGORITHM, request.keyId(),
                                "unsupported signature suite: " + request.suite()));
                if (suite != SignatureSuite.HYBRID_ML_DSA_65_ED25519) {
                    throw new InvalidSignatureException(SignatureCheck.Status.UNKNOWN_ALGORITHM,
                            request.keyId(), "only the hybrid ML-DSA-65 + Ed25519 suite is supported");
                }
                // A hybrid envelope that carries only one component is a downgrade
                // attempt, not a malformed document: report it as a signature failure
                // so the client sees the reason instead of a generic validation error.
                if (request.mlDsa() == null || request.mlDsa().isBlank()
                        || request.ed25519() == null || request.ed25519().isBlank()) {
                    throw new InvalidSignatureException(SignatureCheck.Status.STRIPPED_HYBRID,
                            request.keyId(), "hybrid suite requires both ML-DSA-65 and Ed25519 signatures");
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
