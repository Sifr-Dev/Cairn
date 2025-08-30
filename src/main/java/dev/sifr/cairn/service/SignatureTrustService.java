package dev.sifr.cairn.service;

import dev.sifr.cairn.config.TrustProperties;
import dev.sifr.cairn.domain.AttestationTrust;
import dev.sifr.cairn.domain.CheckpointState;
import dev.sifr.cairn.domain.CheckpointVerification;
import dev.sifr.cairn.domain.HybridSignatureVerifier;
import dev.sifr.cairn.domain.SignatureCheck;
import dev.sifr.cairn.domain.SignatureEnvelope;
import dev.sifr.cairn.domain.SignatureFailure;
import dev.sifr.cairn.domain.SignaturePayload;
import dev.sifr.cairn.domain.SignatureState;
import dev.sifr.cairn.domain.TrustReport;
import dev.sifr.cairn.domain.TrustState;
import dev.sifr.cairn.domain.VerificationKey;
import dev.sifr.cairn.persistence.Attestation;
import dev.sifr.cairn.persistence.Cairn;
import dev.sifr.cairn.persistence.CairnCheckpoint;
import dev.sifr.cairn.persistence.CairnCheckpointRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Combines the independent trust signals for a cairn:
 *
 * <ol>
 *   <li>the stored chain linkage ({@link dev.sifr.cairn.domain.ChainVerifier});</li>
 *   <li>hybrid signatures on every attestation, checked against the builder key
 *       registry and the exact canonical statement;</li>
 *   <li>the latest externally signed checkpoint against the current head.</li>
 * </ol>
 *
 * <p>The result is deliberately split into {@link SignatureState},
 * {@link CheckpointState} and {@link TrustState}; "chain intact" is never reported
 * as "signed by a trusted builder".
 */
@Service
public class SignatureTrustService {

    private final BuilderService builders;
    private final CairnCheckpointRepository checkpoints;
    private final TrustProperties trustProperties;

    public SignatureTrustService(BuilderService builders, CairnCheckpointRepository checkpoints,
                                 TrustProperties trustProperties) {
        this.builders = builders;
        this.checkpoints = checkpoints;
        this.trustProperties = trustProperties;
    }

    @Transactional(readOnly = true)
    public TrustReport evaluate(Cairn cairn, List<Attestation> entries, boolean chainIntact) {
        Map<String, Optional<VerificationKey>> keyCache = new HashMap<>();
        List<AttestationTrust> attestations = new ArrayList<>(entries.size());
        List<SignatureFailure> allFailures = new ArrayList<>();
        int signedEntries = 0;
        int legacyEntries = 0;
        int unsignedEntries = 0;
        boolean anyInvalid = false;

        for (Attestation entry : entries) {
            AttestationTrust trust = evaluateAttestation(cairn, entry, keyCache);
            attestations.add(trust);
            allFailures.addAll(trust.failures());
            switch (trust.state()) {
                case SIGNATURE_VERIFIED -> signedEntries++;
                case LEGACY_UNVERIFIED -> legacyEntries++;
                case UNSIGNED -> unsignedEntries++;
                case SIGNATURE_PARTIAL -> {
                    // A mixed entry still contains at least one valid signature; count it
                    // as signed for the aggregate, but the aggregate remains partial.
                    signedEntries++;
                }
                case SIGNATURE_INVALID -> anyInvalid = true;
            }
        }

        SignatureState signatureState = aggregateSignatureState(entries.size(), signedEntries,
                legacyEntries, unsignedEntries, anyInvalid);

        CheckpointVerification checkpoint = evaluateCheckpoint(cairn, keyCache);
        CheckpointState checkpointState = checkpoint.state();
        TrustState trustState;
        if (!chainIntact) {
            trustState = TrustState.DISTRUSTED;
        } else if (checkpointState == CheckpointState.CHECKPOINT_MISMATCH
                || checkpointState == CheckpointState.CHECKPOINT_INVALID
                || checkpointState == CheckpointState.CHECKPOINT_UNKNOWN_KEY
                || checkpointState == CheckpointState.CHECKPOINT_REVOKED_KEY) {
            trustState = TrustState.DISTRUSTED;
        } else if (signatureState == SignatureState.SIGNATURE_INVALID) {
            trustState = TrustState.DISTRUSTED;
        } else if (entries.isEmpty()) {
            trustState = TrustState.UNVERIFIED;
        } else if (signatureState == SignatureState.SIGNATURE_VERIFIED && checkpointSatisfied(checkpointState)) {
            trustState = TrustState.TRUSTED;
        } else {
            trustState = TrustState.CHAIN_ONLY;
        }

        return new TrustReport(signatureState, trustState, checkpointState, signedEntries,
                legacyEntries, unsignedEntries, attestations, allFailures, checkpoint);
    }

    /**
     * A checkpoint is what keeps the registry from attesting to its own history, so it
     * is required by default. {@code cairn.trust.require-checkpoint-for-trusted=false}
     * is an explicit opt out for deployments that anchor the head somewhere else.
     */
    private boolean checkpointSatisfied(CheckpointState state) {
        if (state == CheckpointState.CHECKPOINT_VERIFIED) {
            return true;
        }
        return !trustProperties.requireCheckpointForTrusted() && state == CheckpointState.CHECKPOINT_MISSING;
    }

    /** Evaluation for a single attestation, used by the read API. */
    @Transactional(readOnly = true)
    public AttestationTrust evaluateAttestation(Cairn cairn, Attestation entry) {
        return evaluateAttestation(cairn, entry, new HashMap<>());
    }

    private AttestationTrust evaluateAttestation(Cairn cairn, Attestation entry,
                                                 Map<String, Optional<VerificationKey>> keyCache) {
        List<SignatureEnvelope> envelopes;
        try {
            envelopes = SignatureEnvelope.parse(entry.getSignaturesJson());
        } catch (IllegalArgumentException e) {
            SignatureFailure failure = new SignatureFailure(entry.getSequence(),
                    SignatureCheck.Status.MALFORMED, null, e.getMessage());
            return new AttestationTrust(entry.getSequence(), SignatureState.SIGNATURE_INVALID,
                    0, 0, List.of(failure));
        }
        if (envelopes.isEmpty()) {
            return new AttestationTrust(entry.getSequence(), SignatureState.UNSIGNED, 0, 0, List.of());
        }

        byte[] expectedDigest = SignaturePayload.attestationDigest(cairn.getId(), entry.getBuilder(),
                entry.getKind().name(), entry.getPayloadJson(), entry.getNote());
        int valid = 0;
        int legacy = 0;
        boolean invalid = false;
        List<SignatureFailure> failures = new ArrayList<>();

        for (SignatureEnvelope envelope : envelopes) {
            if (envelope.isLegacy()) {
                legacy++;
                failures.add(new SignatureFailure(entry.getSequence(),
                        SignatureCheck.Status.LEGACY_UNVERIFIED, envelope.keyId(),
                        "version 1 envelope was recorded but never cryptographically verified"));
                continue;
            }
            VerificationKey key = keyCache.computeIfAbsent(envelope.keyId(), builders::resolve).orElse(null);
            SignatureCheck check;
            if (key == null) {
                check = SignatureCheck.of(SignatureCheck.Status.UNKNOWN_KEY,
                        "no registered key for " + envelope.keyId());
            } else if (!key.builderName().equals(entry.getBuilder())) {
                check = SignatureCheck.of(SignatureCheck.Status.BUILDER_MISMATCH,
                        "key belongs to builder " + key.builderName() + " but the attestation names "
                                + entry.getBuilder());
            } else if (!key.canSignAttestations()) {
                check = SignatureCheck.of(SignatureCheck.Status.WRONG_PURPOSE,
                        "key purpose is " + key.purpose());
            } else if (key.notBefore() != null && entry.getCreatedAt().isBefore(key.notBefore())) {
                check = SignatureCheck.of(SignatureCheck.Status.KEY_NOT_YET_VALID);
            } else if (key.notAfter() != null && entry.getCreatedAt().isAfter(key.notAfter())) {
                check = SignatureCheck.of(SignatureCheck.Status.KEY_EXPIRED);
            } else {
                check = HybridSignatureVerifier.verify(envelope, key, expectedDigest);
            }
            if (check.valid()) {
                valid++;
            } else {
                if (!check.legacy()) {
                    invalid = true;
                }
                failures.add(new SignatureFailure(entry.getSequence(), check.status(),
                        envelope.keyId(), check.detail()));
            }
        }

        SignatureState state;
        if (invalid) {
            state = SignatureState.SIGNATURE_INVALID;
        } else if (valid > 0 && legacy == 0) {
            state = SignatureState.SIGNATURE_VERIFIED;
        } else if (valid > 0) {
            state = SignatureState.SIGNATURE_PARTIAL;
        } else if (legacy > 0) {
            state = SignatureState.LEGACY_UNVERIFIED;
        } else {
            state = SignatureState.UNSIGNED;
        }
        return new AttestationTrust(entry.getSequence(), state, envelopes.size(), valid, failures);
    }

    private CheckpointVerification evaluateCheckpoint(Cairn cairn,
                                                      Map<String, Optional<VerificationKey>> keyCache) {
        Optional<CairnCheckpoint> latest =
                checkpoints.findFirstByCairnIdOrderByCheckpointSequenceDesc(cairn.getId());
        if (latest.isEmpty()) {
            return CheckpointVerification.none();
        }
        CairnCheckpoint checkpoint = latest.get();
        String expectedStatement = SignaturePayload.checkpointStatement(cairn.getId(),
                checkpoint.getCheckpointSequence(), checkpoint.getHeadHash(), checkpoint.getAttestationCount(),
                checkpoint.getChainVersion());
        if (!expectedStatement.equals(checkpoint.getCanonicalStatement())) {
            return new CheckpointVerification(checkpoint.getCheckpointSequence(), checkpoint.getKeyId(),
                    checkpoint.getHeadHash(), checkpoint.getAttestationCount(), CheckpointState.CHECKPOINT_INVALID,
                    SignatureCheck.of(SignatureCheck.Status.MALFORMED,
                            "stored checkpoint statement is not canonical for its fields"), expectedStatement);
        }
        byte[] digest = SignaturePayload.checkpointDigest(cairn.getId(),
                checkpoint.getCheckpointSequence(), checkpoint.getHeadHash(),
                checkpoint.getAttestationCount(), checkpoint.getChainVersion());
        VerificationKey key = keyCache.computeIfAbsent(checkpoint.getKeyId(), builders::resolve).orElse(null);
        if (key == null) {
            return new CheckpointVerification(checkpoint.getCheckpointSequence(), checkpoint.getKeyId(),
                    checkpoint.getHeadHash(), checkpoint.getAttestationCount(),
                    CheckpointState.CHECKPOINT_UNKNOWN_KEY,
                    SignatureCheck.of(SignatureCheck.Status.UNKNOWN_KEY), "checkpoint key is not registered");
        }
        if (key.status() == dev.sifr.cairn.domain.KeyStatus.REVOKED) {
            return new CheckpointVerification(checkpoint.getCheckpointSequence(), checkpoint.getKeyId(),
                    checkpoint.getHeadHash(), checkpoint.getAttestationCount(),
                    CheckpointState.CHECKPOINT_REVOKED_KEY,
                    SignatureCheck.of(SignatureCheck.Status.REVOKED_KEY), "checkpoint key was revoked");
        }
        if (!key.canSignCheckpoints()) {
            return new CheckpointVerification(checkpoint.getCheckpointSequence(), checkpoint.getKeyId(),
                    checkpoint.getHeadHash(), checkpoint.getAttestationCount(), CheckpointState.CHECKPOINT_INVALID,
                    SignatureCheck.of(SignatureCheck.Status.WRONG_PURPOSE),
                    "checkpoint key purpose is " + key.purpose());
        }
        SignatureCheck check = HybridSignatureVerifier.verifyCheckpoint(key, digest,
                checkpoint.getMlDsaSignature(), checkpoint.getEd25519Signature());
        if (!check.valid()) {
            return new CheckpointVerification(checkpoint.getCheckpointSequence(), checkpoint.getKeyId(),
                    checkpoint.getHeadHash(), checkpoint.getAttestationCount(), CheckpointState.CHECKPOINT_INVALID,
                    check, "checkpoint signature did not verify");
        }
        if (!checkpoint.getHeadHash().equals(cairn.getHeadHash())
                || checkpoint.getAttestationCount() != cairn.getAttestationCount()) {
            return new CheckpointVerification(checkpoint.getCheckpointSequence(), checkpoint.getKeyId(),
                    checkpoint.getHeadHash(), checkpoint.getAttestationCount(),
                    CheckpointState.CHECKPOINT_MISMATCH, check,
                    "current head does not match the last externally signed checkpoint");
        }
        return new CheckpointVerification(checkpoint.getCheckpointSequence(), checkpoint.getKeyId(),
                checkpoint.getHeadHash(), checkpoint.getAttestationCount(),
                CheckpointState.CHECKPOINT_VERIFIED, check, "checkpoint matches the current head");
    }

    private static SignatureState aggregateSignatureState(int entries, int signed, int legacy, int unsigned,
                                                          boolean anyInvalid) {
        if (entries == 0) {
            return SignatureState.UNSIGNED;
        }
        if (anyInvalid) {
            return SignatureState.SIGNATURE_INVALID;
        }
        if (signed == entries) {
            return SignatureState.SIGNATURE_VERIFIED;
        }
        if (signed > 0) {
            return SignatureState.SIGNATURE_PARTIAL;
        }
        if (legacy == entries) {
            return SignatureState.LEGACY_UNVERIFIED;
        }
        if (unsigned == entries) {
            return SignatureState.UNSIGNED;
        }
        return SignatureState.SIGNATURE_PARTIAL;
    }
}
