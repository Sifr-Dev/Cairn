# Trust layer

**Languages:** English | [العربية](ar/TRUST.md)

This is the only document that defines the checkpoint requirement and its opt-out.
Other documents describe the signature layer or link here; if one of them restates
the rule, this document wins. It matches the implementation in
`dev.sifr.cairn.domain` and `dev.sifr.cairn.service`. Where the two disagree, the
code is right and this document is a bug.

## What a signature covers

Every statement is canonical JSON with sorted keys and no insignificant whitespace.
The digest is domain separated so a statement from one purpose cannot be replayed as
another:

```
digest = SHA-512(domain-tag || 0x00 || canonical-statement)
```

| Purpose | Domain tag | Statement built by |
|---|---|---|
| Attestation | `cairn-attestation-signature-v2` | `SignaturePayload.attestationStatement` |
| Checkpoint | `cairn-checkpoint-signature-v2` | `SignaturePayload.checkpointStatement` |
| Key registration | `cairn-key-registration-v2` | `SignaturePayload.keyRegistrationStatement` |

Every statement names the suite (`hybrid-ml-dsa-65+ed25519`) and `"v":2`. The
attestation statement also carries the exact canonical payload text and its SHA-256,
so a signature cannot be moved to a re-encoded copy of the same object. Sequence
numbers are deliberately absent: the registry assigns them after the builder signs.

The 64-byte digest is signed twice, over the same bytes:

- **ML-DSA-65** (FIPS 204) over the digest bytes with an empty context string. FIPS
  204 builds the representative as `0x00 || len(ctx) || ctx || M`; Cairn always uses
  the empty context and never accepts a client supplied one.
- **Ed25519** (RFC 8032) over the digest bytes.

Both must verify. There is no Ed25519-only or ML-DSA-only success: an envelope with
one component is `STRIPPED_HYBRID`, and a suite this build does not implement is
`UNKNOWN_ALGORITHM`. Both are reported as `422` with a `signatureStatus` extension.

The digest is stored in the envelope as `sha512:<unpadded base64url>`. On append the
registry recomputes it from the stored canonical statement and compares it before any
public-key operation runs, so a mismatch is `PAYLOAD_DIGEST_MISMATCH` rather than a
signature failure.

## Envelope versions

Version 2 is the hybrid envelope:

```json
{"v":2,"suite":"hybrid-ml-dsa-65+ed25519","keyId":"ci-key-1",
 "payloadDigest":"sha512:<86 base64url characters>",
 "mlDsa":"<unpadded base64url, 3309 bytes>","ed25519":"<unpadded base64url, 64 bytes>"}
```

Version 1 (key id, algorithm label and an opaque value) is parsed for rows written by
earlier releases. It is bound into the chain and reported, but it is never
cryptographically verified and never produces `SIGNATURE_VERIFIED`.

The chain itself is unchanged: entry hashes remain `cairn-chain-v1` with SHA-256. The
signature layer is versioned separately so old chains and offline verifiers keep
working.

## Keys

A key is registered with a proof of possession: both public keys plus an ML-DSA-65
and an Ed25519 signature over the key registration statement. The registry verifies
the proof and rejects the key if either component fails.

| Status | Meaning |
|---|---|
| `ACTIVE` | can sign new attestations and checkpoints |
| `RETIRED` | replaced by a rotation; new statements are refused, old ones still verify as `VALID_RETIRED_KEY` |
| `REVOKED` | untrusted; statements carrying it report `REVOKED_KEY` |

Purpose is `ATTESTATION`, `CHECKPOINT` or `BOTH`. Rows are never deleted, so the
history of trust decisions stays inspectable even after a key is revoked. The registry
holds public keys only and has no signing endpoint.

## Trust states

Verification reports independent answers instead of one:

| Field | Values |
|---|---|
| `chainState` / `outcome` | `CHAIN_INTACT`, `CHAIN_BROKEN`, `EMPTY` |
| `signatureState` | `SIGNATURE_VERIFIED`, `SIGNATURE_PARTIAL`, `SIGNATURE_INVALID`, `LEGACY_UNVERIFIED`, `UNSIGNED` |
| `checkpointState` | `NONE`, `CHECKPOINT_MISSING`, `CHECKPOINT_VERIFIED`, `CHECKPOINT_MISMATCH`, `CHECKPOINT_INVALID`, `CHECKPOINT_UNKNOWN_KEY`, `CHECKPOINT_REVOKED_KEY` |
| `trustState` | `UNVERIFIED`, `CHAIN_ONLY`, `TRUSTED`, `DISTRUSTED` |

`UNVERIFIED` means the chain is empty or nothing has been verified. `CHAIN_ONLY` means
the linkage is intact, but the signatures are not fully verified or no checkpoint exists
while the checkpoint requirement is on. `DISTRUSTED` means the chain is broken, a
signature is invalid or revoked, or a stored checkpoint cannot be verified or does not
match the current head.

The stored cairn status follows the same decision: `TRUSTED`, `CHAIN_INTACT`,
`FAILED`, `UNVERIFIED` or `REVOKED`. `REVOKED` is terminal and is preserved by later
verification runs.

## The checkpoint requirement and the opt-out

This section is the single definition of both properties.

A cairn is `TRUSTED` only when all three conditions hold:

1. the stored chain recomputes to the recorded head and count (`CHAIN_INTACT`);
2. every attestation reports `SIGNATURE_VERIFIED` against an active or retired
   registered key, with both hybrid components present;
3. the latest checkpoint is `CHECKPOINT_VERIFIED`, its key is registered for
   checkpoints, and its head hash and attestation count equal the current head hash
   and count.

If conditions 1 and 2 hold but no checkpoint exists, the result is `CHAIN_ONLY` with
`checkpointState=CHECKPOINT_MISSING`. A checkpoint that exists but does not match the
current head is `CHECKPOINT_MISMATCH` and the cairn is `DISTRUSTED`; a checkpoint with
an invalid signature, unknown key or revoked key is also `DISTRUSTED`.

`cairn.trust.require-checkpoint-for-trusted=false`, or the environment variable
`CAIRN_REQUIRE_CHECKPOINT=false`, is the only opt-out. When it is set, a missing
checkpoint is treated as satisfied, so conditions 1 and 2 alone can reach `TRUSTED`.
The opt-out does not relax any other condition: a checkpoint that exists must still
verify and match, an invalid signature is still `DISTRUSTED`, and a broken chain is
still `DISTRUSTED`. The default is `true`.

The opt-out exists for a deployment that anchors the head in another system it trusts
at least as much, for example a separate KMS, an HSM-backed signing service or an
independent log. It gives up detection of a full re-forge by anyone who can rewrite
every row and the recorded head. A signature stored in the same database as the data
it protects does not replace the checkpoint.

## Strict and legacy mode

`cairn.trust.mode=STRICT` is the default. It refuses unsigned appends and version 1
envelopes with `UNSIGNED` or `LEGACY_UNVERIFIED`.

`cairn.trust.mode=LEGACY` is an explicit migration window for producers that have not
moved to hybrid keys yet. It records legacy envelopes and keeps verifying version 2
envelopes when present, but a legacy row is still reported as `LEGACY_UNVERIFIED` and
can never make a cairn `TRUSTED`.

## Checkpoints

A checkpoint is a hybrid signature over the current head, made outside the registry:

1. `GET /api/v1/cairns/{id}/checkpoint` returns the next sequence, the head hash, the
   attestation count, the chain version, the canonical statement and the digest.
2. The signer signs the digest with a registered `CHECKPOINT` or `BOTH` key.
3. `POST /api/v1/cairns/{id}/checkpoints` verifies the signature and stores the
   checkpoint together with the statement it signed.

The head and count are read from the stored cairn, never from the request, so a client
cannot checkpoint a head that is not the current one. The sequence must be the next
one; an out of order submission is `409`. Verification then requires the latest
checkpoint to match the current head and count, otherwise the state is
`CHECKPOINT_MISMATCH` and the cairn is distrusted.

A checkpoint is what makes a full re-forge detectable: an actor who can rewrite every
row can also rewrite the head, but cannot produce a checkpoint signature over the new
head without the checkpoint key. The checkpoint must be kept outside the database and
checked there; a copy stored only inside the same database proves nothing.

## What this layer does not do

- It does not prove that a builder was honest or that the predicate is true.
- It does not bind a builder to an external identity. Registration is a proof of
  possession of a key; an `ADMIN` asserts that the key belongs to that builder. Keyless
  and OIDC identity binding are not implemented.
- It does not protect against a compromised `ADMIN`, who can register a key for any
  builder.
- It does not sign. Signing, key custody and nonce generation are the client's
  responsibility; deterministic and hedged ML-DSA signatures are both accepted.
