# Threat model

**Languages:** English | [العربية](ar/THREAT-MODEL.md)

## What Cairn is defending against

The registry records evidence about artifacts. The property it can actually enforce is
**detectability of modification**: if data was changed after it was written, a
verification run must say so and point at the link that broke.

It cannot stop an actor with unrestricted write access to the database from rewriting
history. It cannot tell you whether a builder was honest. Those require signatures and
external anchors, which are not implemented.

## Assets

1. **Cairn headers** — subject, digest, media type. Determining *which* artifact a
   record is about.
2. **Attestation bodies** — builder identity, predicate JSON, notes, signature
   envelopes.
3. **Chain linkage** — the ordering and completeness of attestations.
4. **Verification outcomes** — whether the registry last found the chain intact.
5. **Credentials** — client secrets, JWT signing key, database password.

## Trust boundaries

```
client ──TLS──> reverse proxy ──> Cairn (JWT bearer, role checks) ──> PostgreSQL
                                                                       │
                                                          backups / replicas / operators
```

The service trusts: its own process memory, the JWT signing key, the database contents
at read time, and the clock. It does not trust clients, request headers other than
within validated formats, or payload contents.

## Guarantees, by attack

| Attack | Detected? | Mechanism | Residual risk |
|---|---|---|---|
| Edit one attestation's payload | Yes | stored payload re-hashes to a different digest (`PAYLOAD_DIGEST_MISMATCH`) | none for detection; the edited value was still served before verification ran |
| Edit an entry's recorded hash | Yes | entry hash recomputation and successor `prevHash` mismatch | — |
| Delete a middle attestation | Yes | sequence gap, `prevHash` mismatch, count mismatch | — |
| Reorder attestations | Yes | sequence/`prevHash` mismatch | — |
| Append an unrecorded attestation | Yes | head and count mismatch | — |
| Change the recorded head hash | Yes | `HEAD_MISMATCH` | — |
| Change the cairn header (subject/digest/media) | Yes | genesis hash no longer recomputes | — |
| Rewrite the entire chain, count and head consistently | **No** | — | inherent to hash chains without an external anchor; see below |
| Insert a cairn for a different artifact | Partially | uniqueness on `(subject, digest)`; nothing prevents a new subject | registry-level authenticity is not established |
| Replay a valid attestation into another cairn | No | an attacker with write access can create any chain | — |
| Forge a signature envelope | Not checked | only syntax and algorithm allow-list | **the registry does not verify signatures** |
| Steal a reader token | Data disclosure | short TTL (15 min), no read audit log | no per-subject scoping; readers see everything |
| Steal an attestor token | Data integrity | role check, chain remains internally consistent | attacker can append legitimate-looking evidence |
| Steal an admin token | Revocation, metrics | — | admin cannot rewrite history through the API; direct DB access is the real risk |
| Guess a client secret | Low | constant-time comparison, not-found and wrong-secret are indistinguishable | no lockout; rate limiting is the only brake |
| Replay an old `If-Match` | No effect | 412 with the current ETag | — |
| Concurrent appends silently fork | Prevented | `If-Match` + JPA `@Version` | a client that ignores ETags gets errors, not corruption |

## The re-forge problem, stated plainly

`ChainVerifierTest#fullyReforgedChainIsInternallyConsistent` is a passing test that
proves an internally consistent chain can be constructed from scratch. This is not a
bug in the implementation; it is the limit of a self-contained hash chain.

Detecting a full re-forge requires one of:

- a signature over the head hash held outside the database (cosign, KMS, HSM);
- publication to an append-only log with independent witnesses (Rekor, a Merkle
  checkpoint);
- storage that cannot be rewritten (WORM bucket, append-only database role plus
  immutable backups).

The practical mitigation available today is operational: give the application a
database role with `INSERT`/`SELECT` on `cairn` and `attestation` but no `UPDATE` or
`DELETE`, and keep backups on immutable storage. Note that the application itself needs
`UPDATE` on `cairn` to record verification and revocation, so split privileges if you
take this route (for example: verification writes to a separate audit table).

## Signature handling

The API accepts up to 16 signature envelopes per attestation:

```json
{"keyId":"ci-key-1","algorithm":"ed25519","value":"<hex or base64>"}
```

Validated: `keyId` characters and length, algorithm against an allow-list
(`ed25519`, `ecdsa-p256-sha256`, `rsa-pss-sha256`, `minisign`, `pgp`), value encoding
and length. Bound into the chain: the entire canonical signature array, including
order. **Not done:** fetching the key, checking the signature bytes, checking key
revocation or identity binding.

Calling a cairn `VERIFIED` therefore means *the chain recomputes*, not *the signatures
are valid*.

## Authorisation model

Roles are flat and global: `READER < ATTESTOR < ADMIN`, expanded at token conversion.
There is no ownership, namespace or per-subject scope. Any attestor can append to any
cairn; any reader can read every cairn. For multi-team use this is the first thing to
change.

Token characteristics: HS256, 15-minute TTL, `iss` validated, `sub` is the client id,
`roles` claim expanded to authorities, no refresh tokens, no revocation list.

## Input handling

- Request bodies are parsed by Jackson with a bounded nesting depth in the canonical
  writer (32 levels) and a 64 KiB canonical payload limit (`413` otherwise).
- Subject must be URI-shaped, digest must be `sha256:` + 64 lowercase hex, media type
  must be `type/subtype`, notes are capped at 2,000 characters.
- Unknown JSON fields are ignored by the default mapper configuration; this is a
  compatibility choice, not a security control.
- Problem responses never include exception messages from unexpected failures; the
  correlation id is the only handle to the server-side log entry.
- Error responses for authentication are identical for unknown client and wrong secret.

## Denial of service

- Per-principal token bucket (default 120/min, burst 120) inside the security chain.
  In-memory, per replica, no persistence — see OPERATIONS.md.
- `GET /cairns/{id}` returns the whole chain; a very large chain is an expensive
  response. Payload size is capped, entry count is not. This is a known limitation.
- Verification is synchronous and O(n). A caller with ATTESTOR can repeatedly verify a
  large chain; the rate limiter is the only brake.

## Out of scope

- Network-level attacks (TLS termination, proxy hardening).
- PostgreSQL hardening, backup encryption, operator insider access.
- Build-system compromise: Cairn records what it is told.
- Supply-chain attacks on Cairn's own dependencies and build.
