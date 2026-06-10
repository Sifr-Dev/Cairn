# Threat model

**Languages:** English | [العربية](ar/THREAT-MODEL.md)

## What Cairn defends against

The registry records evidence about artifacts. The property it can enforce is
**detectability of modification**: if data was changed after it was written, a
verification run must say so and point at the link that broke.

It cannot stop an actor with unrestricted write access to the database from rewriting
history silently, and it cannot prove that a builder was honest. Hybrid signatures bind
a statement to a key registered for that builder, and an external checkpoint makes a
rewritten head detectable. Neither turns the operator's assertion that a key belongs to
a builder into proof of identity. The checkpoint requirement and its single opt-out
are defined in [TRUST.md](TRUST.md).

## Assets

1. **Cairn headers**: subject, digest, media type. Determining which artifact a record
   is about.
2. **Attestation bodies**: builder identity, predicate JSON, notes, signature
   envelopes.
3. **Chain linkage**: the ordering and completeness of attestations.
4. **Verification outcomes**: whether the registry last found the chain intact.
5. **Registered builder keys**: which public key can sign for which builder.
6. **Credentials**: client secrets, JWT signing key, database password.

## Trust boundaries

```
client ──TLS──> reverse proxy ──> Cairn (JWT bearer, role checks) ──> PostgreSQL
                                                                       │
                                                          backups / replicas / operators
```

The service trusts its own process memory, the JWT signing key, the database contents
at read time, and the clock. It does not trust clients, request headers outside
validated formats, or payload contents.

## Guarantees, by attack

| Attack | Detected? | Mechanism | Residual risk |
|---|---|---|---|
| Edit one attestation's payload | Yes | stored payload re-hashes to a different digest (`PAYLOAD_DIGEST_MISMATCH`) | the edited value was served before verification ran |
| Edit an entry's recorded hash | Yes | entry hash recomputation and successor `prevHash` mismatch | none |
| Delete a middle attestation | Yes | sequence gap, `prevHash` mismatch, count mismatch | none |
| Reorder attestations | Yes | sequence and `prevHash` mismatch | none |
| Append an unrecorded attestation | Yes | head and count mismatch | none |
| Change the recorded head hash | Yes | `HEAD_MISMATCH` | none |
| Change the subject, digest or media type of a cairn | Yes | genesis hash no longer recomputes | none |
| Change the description of a cairn | No | description is not in the genesis pre-image | metadata only; it is write-once through the API but not covered by chain verification |
| Rewrite the entire chain, count and head consistently | With a checkpoint kept outside the database | the latest checkpoint no longer matches the head (`CHECKPOINT_MISMATCH`) | without an external anchor a re-forge is undetectable; see below |
| Insert a cairn for a different artifact | Partially | uniqueness on `(subject, digest)`; nothing prevents a new subject | registry-level authenticity is not established |
| Replay a valid attestation into another cairn | No | an attacker with write access can create any chain | none |
| Forge a signature envelope | Yes | both ML-DSA-65 and Ed25519 are verified against the registered key over the recomputed statement digest | a compromised builder key signs as that builder |
| Strip one hybrid component | Yes | a hybrid envelope must carry both; otherwise `STRIPPED_HYBRID` (`422`) | none |
| Name an unimplemented suite | Yes | `UNKNOWN_ALGORITHM` (`422`), rejected before storage | none |
| Sign with a revoked key | Yes | `REVOKED_KEY` on append; stored entries that carry it report `REVOKED_KEY` and distrusted evidence | statements made before the compromise stay cryptographically valid |
| Sign a checkpoint with a foreign or retired key | Yes | the key must be registered, active and permitted to sign checkpoints | a compromised checkpoint key |
| Steal a reader token | Data disclosure | short TTL (15 minutes), no read audit log | no per-subject scoping; readers see everything |
| Steal an attestor token | Data integrity | role check, chain remains internally consistent | attacker can append legitimate-looking evidence |
| Steal an admin token | Revocation, metrics | none | admin cannot rewrite history through the API; direct database access is the real risk |
| Guess a client secret | Low | constant-time comparison, not-found and wrong-secret are indistinguishable | no lockout; rate limiting is the only brake |
| Replay an old `If-Match` | No effect | 412 with the current ETag | none |
| Concurrent appends silently fork | Prevented | `If-Match` plus JPA `@Version` | a client that ignores ETags gets errors, not corruption |

## The re-forge limit

`ChainVerifierTest#fullyReforgedChainIsInternallyConsistent` is a passing test that
proves an internally consistent chain can be constructed from scratch. This is not a
bug in the implementation. It is the limit of a self-contained hash chain.

The checkpoint layer addresses it as far as the registry can. A checkpoint is a hybrid
signature over the head made with a key the registry does not hold, and verification
compares the latest checkpoint with the current head. It only works if the checkpoint
is kept outside the database: a signature stored next to the data it protects can be
rewritten with it. Publication to an append-only log with independent witnesses
(Rekor, a Merkle log) is not implemented.

Operational mitigations, in order of strength:

1. Keep checkpoints in a separate system (KMS, HSM, independent store) and verify them
   there.
2. Publish the head to an append-only log with independent witnesses.
3. Use storage that cannot be rewritten: a WORM bucket, or an append-only database role
   plus immutable backups.

The application itself needs `UPDATE` on `cairn` to record verification and revocation.
A deployment that splits privileges moves verification writes to a separate audit table
rather than granting the request path broad write access.

## Authorisation model

Roles are flat and global: `READER < ATTESTOR < ADMIN`, expanded at token conversion.
There is no ownership, namespace or per-subject scope. Any attestor can append to any
cairn; any reader can read every cairn. For multi-team use this is the first thing to
change.

The key registry inherits that model. Any `ADMIN` can register a key under any builder
name, so a stolen admin token can mint a builder key and then sign as that builder. Key
registration is an operator assertion about key ownership, not an external identity
check.

Token characteristics: HS256, 15-minute TTL, `iss` validated, `sub` is the client id,
`roles` claim expanded to authorities, no refresh tokens, no revocation list.

## Input handling

- Request bodies are parsed by Jackson with a bounded nesting depth in the canonical
  writer (32 levels) and a 64 KiB canonical payload limit (`413` otherwise).
- Subject must be URI-shaped, digest must be `sha256:` plus 64 lowercase hex
  characters, media type must be `type/subtype`, and notes are capped at 2,000
  characters.
- Unknown JSON fields are ignored by the default mapper configuration. This is a
  compatibility choice, not a security control.
- Problem responses never include exception messages from unexpected failures. The
  correlation id is the only handle to the server-side log entry.
- Authentication errors are identical for an unknown client and a wrong secret.

## Denial of service

- Per-principal token bucket (default 120 per minute, burst 120) inside the security
  chain. It is in memory, per replica and not persisted. See
  [OPERATIONS.md](OPERATIONS.md).
- `GET /cairns/{id}` returns the whole chain; a very large chain is an expensive
  response. Payload size is capped, entry count is not. This is a known limitation.
- Verification is synchronous and O(n). A caller with `ATTESTOR` can repeatedly verify
  a large chain; the rate limiter is the only brake.

## Out of scope

- Network-level attacks: TLS termination and proxy hardening.
- PostgreSQL hardening, backup encryption and operator insider access.
- Build-system compromise. Cairn records what it is told.
- Supply-chain attacks on Cairn's own dependencies and build.
- Post-quantum confidentiality. Cairn signs and verifies statements; it does not
  provide a post-quantum transport.
