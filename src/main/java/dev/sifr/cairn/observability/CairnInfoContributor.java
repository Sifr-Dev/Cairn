package dev.sifr.cairn.observability;

import dev.sifr.cairn.domain.ChainHasher;
import dev.sifr.cairn.domain.SignatureSuite;
import dev.sifr.cairn.service.CairnService;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.stereotype.Component;

/** Exposes the chain format and operational limits at {@code /actuator/info}. */
@Component
public class CairnInfoContributor implements InfoContributor {

    @Override
    public void contribute(Info.Builder builder) {
        builder.withDetail("cairn", java.util.Map.of(
                "chainFormat", ChainHasher.CHAIN_VERSION,
                "maxPayloadBytes", CairnService.MAX_PAYLOAD_BYTES,
                "hashAlgorithm", "SHA-256",
                "signatureSuite", SignatureSuite.HYBRID_ML_DSA_65_ED25519.wire(),
                "signatureHash", "SHA-512",
                "signatureVersion", SignatureSuite.HYBRID_ML_DSA_65_ED25519.version()));
    }
}
