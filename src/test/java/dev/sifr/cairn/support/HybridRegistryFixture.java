package dev.sifr.cairn.support;

import dev.sifr.cairn.domain.AttestationKind;
import dev.sifr.cairn.domain.CanonicalJson;
import dev.sifr.cairn.domain.KeyPurpose;
import dev.sifr.cairn.domain.SignatureSuite;
import dev.sifr.cairn.persistence.BuilderIdentity;
import dev.sifr.cairn.service.AppendAttestationCommand;
import dev.sifr.cairn.service.BuilderService;
import dev.sifr.cairn.service.CreateBuilderCommand;
import dev.sifr.cairn.service.RegisterKeyCommand;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * Test-only glue for service-level integration tests: registers a builder with an
 * active hybrid key through the real registry path and produces signed append
 * commands. Database tests therefore exercise the same signature verification as
 * the HTTP API instead of bypassing it.
 */
public final class HybridRegistryFixture {

    private final String builderName;
    private final HybridTestKeys keys;

    private HybridRegistryFixture(String builderName, HybridTestKeys keys) {
        this.builderName = builderName;
        this.keys = keys;
    }

    public static HybridRegistryFixture register(BuilderService builders, String builderName, String actor)
            throws org.bouncycastle.crypto.CryptoException {
        BuilderIdentity builder = builders.create(new CreateBuilderCommand(builderName, builderName, null), actor);
        HybridTestKeys keys = HybridTestKeys.generate(builderName + "-key-1");
        Instant notBefore = Instant.parse("2025-04-15T00:00:00Z");
        HybridTestKeys.RegistrationProof proof = keys.registrationProof(builder.getId(), builderName,
                KeyPurpose.BOTH, notBefore, null);
        builders.registerKey(builder.getId(), new RegisterKeyCommand(keys.keyId(),
                SignatureSuite.HYBRID_ML_DSA_65_ED25519, KeyPurpose.BOTH, keys.ed25519PublicKey(),
                keys.mlDsaPublicKey(), notBefore, null, proof.mlDsaProof(), proof.ed25519Proof()), actor);
        return new HybridRegistryFixture(builderName, keys);
    }

    /** A signed BUILD attestation over the canonical form of {@code predicateJson}. */
    public AppendAttestationCommand append(UUID cairnId, JsonMapper mapper, String predicateJson, String note)
            throws org.bouncycastle.crypto.CryptoException {
        String canonical = CanonicalJson.write(mapper.readTree(predicateJson));
        return new AppendAttestationCommand(AttestationKind.BUILD, builderName, mapper.readTree(predicateJson),
                List.of(keys.attestationEnvelope(cairnId, builderName, "BUILD", canonical, note)), note);
    }
}
