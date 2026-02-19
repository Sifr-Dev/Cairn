package dev.sifr.cairn.service;

import dev.sifr.cairn.domain.HybridSignatureVerifier;
import dev.sifr.cairn.domain.KeyPurpose;
import dev.sifr.cairn.domain.KeyStatus;
import dev.sifr.cairn.domain.SignatureCheck;
import dev.sifr.cairn.domain.SignaturePayload;
import dev.sifr.cairn.domain.SignatureSuite;
import dev.sifr.cairn.domain.VerificationKey;
import dev.sifr.cairn.persistence.BuilderIdentity;
import dev.sifr.cairn.persistence.BuilderKey;
import dev.sifr.cairn.persistence.BuilderKeyRepository;
import dev.sifr.cairn.persistence.BuilderRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builder identity and hybrid key lifecycle.
 *
 * <p>Key registration is a proof of possession: the caller supplies both public
 * keys and an ML-DSA-65 + Ed25519 signature over the domain-separated registration
 * statement. The registry never accepts a key that the caller cannot sign with.
 * Rotation retires the previous key; revocation marks it untrusted. Rows are never
 * deleted, so the history of trust decisions remains inspectable.
 */
@Service
public class BuilderService {

    private static final int MAX_KEY_ID = 128;
    private static final int MAX_REASON = 500;

    private final BuilderRepository builders;
    private final BuilderKeyRepository keys;
    private final Clock clock;

    public BuilderService(BuilderRepository builders, BuilderKeyRepository keys, Clock clock) {
        this.builders = builders;
        this.keys = keys;
        this.clock = clock;
    }

    @Transactional
    public BuilderIdentity create(CreateBuilderCommand command, String actor) {
        validateName(command.name());
        if (builders.existsByName(command.name())) {
            throw new DuplicateBuilderException(command.name());
        }
        BuilderIdentity builder = new BuilderIdentity(UUID.randomUUID(), command.name(),
                command.displayName(), command.description(), actor, clock.instant());
        try {
            return builders.saveAndFlush(builder);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateBuilderException(command.name());
        }
    }

    @Transactional(readOnly = true)
    public BuilderIdentity require(UUID id) {
        return builders.findById(id).orElseThrow(() -> new BuilderNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public BuilderIdentity requireByName(String name) {
        return builders.findByName(name).orElseThrow(() -> new BuilderNotFoundException(name));
    }

    @Transactional(readOnly = true)
    public List<BuilderIdentity> list() {
        return builders.findAll();
    }

    @Transactional(readOnly = true)
    public List<BuilderKey> keys(UUID builderId) {
        require(builderId);
        return keys.findAllByBuilderIdOrderByCreatedAtAsc(builderId);
    }

    @Transactional
    public BuilderKey registerKey(UUID builderId, RegisterKeyCommand command, String actor) {
        BuilderIdentity builder = require(builderId);
        validateKey(command, builder);
        if (keys.existsByKeyId(command.keyId())) {
            throw new DuplicateKeyException(command.keyId());
        }
        BuilderKey key = new BuilderKey(UUID.randomUUID(), builder, command.keyId(),
                command.suite().wire(), command.purpose(), command.ed25519PublicKey(),
                command.mlDsaPublicKey(), command.notBefore(), command.notAfter(), null,
                actor, clock.instant());
        try {
            return keys.saveAndFlush(key);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateKeyException(command.keyId());
        }
    }

    /**
     * Registers a replacement key and retires the old one in the same transaction.
     * Historical signatures made with the retired key still verify.
     */
    @Transactional
    public Rotation rotate(UUID builderId, String oldKeyId, RegisterKeyCommand command, String actor) {
        BuilderIdentity builder = require(builderId);
        BuilderKey old = requireKey(builderId, oldKeyId);
        if (old.getStatus() != KeyStatus.ACTIVE) {
            throw new InvalidStateException("key " + oldKeyId + " is " + old.getStatus()
                    + " and cannot be rotated");
        }
        if (command.purpose() != old.getPurpose()) {
            throw new IllegalArgumentException("a rotation must preserve the key purpose " + old.getPurpose());
        }
        if (oldKeyId.equals(command.keyId())) {
            throw new DuplicateKeyException(command.keyId());
        }
        validateKey(command, builder);
        if (keys.existsByKeyId(command.keyId())) {
            throw new DuplicateKeyException(command.keyId());
        }
        Instant now = clock.instant();
        BuilderKey replacement = new BuilderKey(UUID.randomUUID(), builder, command.keyId(),
                command.suite().wire(), command.purpose(), command.ed25519PublicKey(),
                command.mlDsaPublicKey(), command.notBefore(), command.notAfter(), oldKeyId,
                actor, now);
        old.retire(now);
        keys.save(old);
        try {
            BuilderKey saved = keys.saveAndFlush(replacement);
            return new Rotation(saved, old);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateKeyException(command.keyId());
        }
    }

    @Transactional
    public BuilderKey revoke(UUID builderId, String keyId, String reason, String actor) {
        BuilderKey key = requireKey(builderId, keyId);
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("a revocation reason is required");
        }
        if (reason.length() > MAX_REASON) {
            throw new IllegalArgumentException("revocation reason must be at most " + MAX_REASON + " characters");
        }
        if (key.getStatus() == KeyStatus.REVOKED) {
            throw new InvalidStateException("key " + keyId + " is already revoked");
        }
        key.revoke(reason, clock.instant());
        return keys.saveAndFlush(key);
    }

    @Transactional(readOnly = true)
    public Optional<VerificationKey> resolve(String keyId) {
        if (keyId == null) {
            return Optional.empty();
        }
        return keys.findByKeyId(keyId).map(BuilderService::toVerificationKey);
    }

    @Transactional(readOnly = true)
    public Optional<VerificationKey> resolve(String builderName, String keyId) {
        return resolve(keyId).filter(key -> key.builderName().equals(builderName));
    }

    @Transactional(readOnly = true)
    public BuilderKey requireKey(UUID builderId, String keyId) {
        require(builderId);
        BuilderKey key = keys.findByKeyId(keyId).orElseThrow(() -> new KeyNotFoundException(keyId));
        if (!key.getBuilder().getId().equals(builderId)) {
            throw new KeyNotFoundException(keyId);
        }
        return key;
    }

    public static VerificationKey toVerificationKey(BuilderKey key) {
        return new VerificationKey(key.getKeyId(), key.getBuilder().getId(), key.getBuilder().getName(),
                key.getSuite(), key.getEd25519PublicKey(), key.getMlDsaPublicKey(), key.getStatus(),
                key.getPurpose(), key.getNotBefore(), key.getNotAfter(), key.getRevokedAt());
    }

    private void validateKey(RegisterKeyCommand command, BuilderIdentity builder) {
        if (command.keyId() == null || command.keyId().isBlank() || command.keyId().length() > MAX_KEY_ID) {
            throw new IllegalArgumentException("keyId must be 1.." + MAX_KEY_ID + " characters");
        }
        if (command.suite() != SignatureSuite.HYBRID_ML_DSA_65_ED25519) {
            throw new IllegalArgumentException("only the hybrid ML-DSA-65 + Ed25519 suite is supported");
        }
        if (command.purpose() == null) {
            throw new IllegalArgumentException("purpose is required");
        }
        if (command.notBefore() == null) {
            throw new IllegalArgumentException("notBefore is required");
        }
        if (command.notAfter() != null && !command.notAfter().isAfter(command.notBefore())) {
            throw new IllegalArgumentException("notAfter must be after notBefore");
        }
        HybridSignatureVerifier.decodeBase64Url(command.ed25519PublicKey(),
                HybridSignatureVerifier.ED25519_PUBLIC_KEY_BYTES, "Ed25519 public key");
        HybridSignatureVerifier.decodeBase64Url(command.mlDsaPublicKey(),
                HybridSignatureVerifier.ML_DSA_65_PUBLIC_KEY_BYTES, "ML-DSA public key");

        byte[] digest = SignaturePayload.keyRegistrationDigest(builder.getId(), builder.getName(),
                command.keyId(), command.purpose().name(), command.ed25519PublicKey(), command.mlDsaPublicKey(),
                command.notBefore().toString(), command.notAfter() == null ? null : command.notAfter().toString());
        SignatureCheck check = HybridSignatureVerifier.verifyRegistration(command.mlDsaPublicKey(),
                command.ed25519PublicKey(), digest, command.mlDsaProof(), command.ed25519Proof());
        if (!check.valid()) {
            throw new InvalidSignatureException(check.status(), command.keyId(),
                    "key registration proof did not verify: " + check.status());
        }
    }

    private static void validateName(String name) {
        if (name == null || name.isBlank() || name.length() > 256) {
            throw new IllegalArgumentException("builder name must be 1..256 characters");
        }
    }

    /** New key plus the key it replaced, returned from a rotation. */
    public record Rotation(BuilderKey replacement, BuilderKey retired) {
    }
}
