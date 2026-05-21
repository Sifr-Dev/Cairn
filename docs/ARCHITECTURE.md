# Architecture

**Languages:** English | [العربية](ar/ARCHITECTURE.md)

Cairn is a stateless HTTP registry that stores artifact provenance as immutable
headers and append-only hash chains. This document describes how the running
service is put together, how a request becomes a stored link, and which invariants
the code depends on. The trust rule itself is defined once in
[TRUST.md](TRUST.md). The threat model, verification and operations are separate
documents.

## Runtime shape

The service is a Spring Boot 4.2 application on Java 27. It exposes JSON over HTTP,
uses PostgreSQL 17 in production (the DDL is written to run on PostgreSQL 16 or newer),
and supports H2 2.5 in PostgreSQL compatibility mode for local runs and tests. Flyway
owns the schema. Hibernate runs with `ddl-auto: validate`, so the mapping must match the
migrated schema or the service refuses to start.

There is no cache, no embedded queue and no background worker. Every request is
served by the application process, and every state change is one database
transaction. The only in-process state is the rate limiter, which is admission
control rather than a source of truth.

## Component map

| Package | Responsibility |
|---|---|
| `dev.sifr.cairn.domain` | Canonical JSON, chain hashing, chain verification, signature statements, envelope parsing, hybrid signature verification, trust states |
| `dev.sifr.cairn.persistence` | JPA entities and Spring Data repositories for cairns, attestations, builders, keys and checkpoints |
| `dev.sifr.cairn.service` | Use cases: create, append, verify, revoke, builder and key lifecycle, checkpoint submission |
| `dev.sifr.cairn.api` | Controllers, request and response DTOs, mapping, RFC 7807 exception handling |
| `dev.sifr.cairn.security` | JWT authorities, token issuance, authentication entry point, access denied handler, rate limiting, correlation id |
| `dev.sifr.cairn.config` | Security chain, CORS, OpenAPI, configuration properties, production safety check |
| `dev.sifr.cairn.observability` | Micrometer meters and the actuator info contributor |

The domain package has no Spring dependency. Hash and signature logic can be
exercised directly from tests and from an offline verifier.

## Request path

1. Tomcat accepts the request. `CorrelationIdFilter` accepts a valid
   `X-Request-Id` in `[A-Za-z0-9._-]{8,64}` or generates one, and stores it in the
   logging context and the request attributes.
2. Spring Security authenticates a bearer token through the resource server. The
   `roles` claim is expanded into `ROLE_READER`, `ROLE_ATTESTOR` and `ROLE_ADMIN`.
3. `RateLimitFilter` runs after bearer authentication so the bucket key is the
   authenticated client when one is present.
4. The controller validates its DTO and checks the method-level role with
   `@PreAuthorize`.
5. The service method opens one transaction, loads the aggregate, enforces the
   state transition and writes the rows.
6. The response is mapped back to a DTO. On reads of a chain entry, the mapper
   evaluates signature status against the current key registry.

Authentication and authorization failures are written as RFC 7807 documents by the
security entry point, access denied handler and rate limiter, so a client sees the
same error shape before and after Spring MVC.

## Data model

The schema is created by two forward-only Flyway migrations.

| Table | Purpose | Important constraints |
|---|---|---|
| `cairn` | Write-once artifact header and current chain pointer | primary key `id`, unique `(subject, subject_digest)`, status check, non-negative count |
| `attestation` | One chain link | primary key `id`, foreign key to `cairn`, unique `(cairn_id, seq_no)`, sequence greater than zero |
| `builder` | Operator-asserted builder identity | primary key `id`, unique `name` |
| `builder_key` | Registered hybrid public key and lifecycle | primary key `id`, foreign key to `builder`, unique `key_id`, status and purpose checks |
| `cairn_checkpoint` | Externally signed checkpoint | primary key `id`, foreign key to `cairn`, unique `(cairn_id, checkpoint_sequence)` |

`cairn.version` is the JPA optimistic-lock counter and the source of the HTTP ETag.
`cairn.head_hash`, `attestation_count`, `signature_state`, `trust_state`,
`checkpoint_state` and `last_checkpoint_sequence` are derived state written during
append and verification. They are not independent sources of truth: verification
recomputes the chain and compares the result with these columns.

`subject`, `subject_digest` and `media_type` are write-once and are committed by the
genesis hash, so editing one makes the first link fail to verify. `description` is also
write-once at the mapping level (`updatable = false`) but it is not in the genesis
pre-image, so verification does not cover it.

## Chain format

The chain format is `cairn-chain-v1`. It is deliberately independent of the
signature format.

```
genesisHash = SHA-256(frame("v", "cairn-chain-v1")
                    frame("kind", "genesis")
                    frame("cairn", cairnId)
                    frame("subject", subject)
                    frame("digest", subjectDigest)
                    frame("media", mediaType))

entryHash(n) = SHA-256(frame("v", "cairn-chain-v1")
                     frame("kind", "entry")
                     frame("cairn", cairnId)
                     frame("seq", n)
                     frame("type", kind)
                     frame("builder", builder)
                     frame("payload", payloadDigest)
                     frame("signatures", signaturesJson)
                     frame("note", note)
                     frame("prev", prevHash))
```

`frame(name, value)` writes `name:<UTF-8 byte length>:<value>\n`. A null value is
written as `name:~`, which cannot collide with an empty string. Length prefixing
means a value cannot be shifted across a delimiter to produce the same pre-image.
`prevHash(1)` is the genesis hash and `prevHash(n)` is `entryHash(n-1)`.

The verifier walks the stored rows in sequence order and checks four things for
every link: the stored payload text still hashes to `payload_digest`, the entry hash
recomputes from the stored fields, the sequence is continuous, and `prev_hash`
matches the preceding link. It then compares the final link with the recorded head
hash and the row count with the recorded count. Every defect is reported with a
sequence number. The verifier follows the recorded link rather than the recomputed
one so a broken interior link is reported separately from head tampering.

## Canonical JSON

Predicates are canonicalised before they are hashed: object keys are sorted by code
point, numbers are normalised, escaping is minimal, and insignificant whitespace is
removed. The canonical text is stored as `payload_json` and that exact text is
re-hashed on every verification. The service does not re-serialise the object when
it verifies.

The canonical writer bounds nesting at 32 levels. The canonical payload is capped at
64 KiB, and a larger document is rejected with `413`. Notes are capped at 2,000
characters. Signature JSON is also canonical and its order is part of the entry
hash, so two identical signature sets in a different order produce different links.

## Signature layer

Signatures sit beside the chain, not inside its hash algorithm. Entry hashes remain
`cairn-chain-v1` with SHA-256; the signature layer is versioned separately so old
chains and offline verifiers keep working.

Every signed statement is canonical JSON. The digest is domain separated:

```
digest = SHA-512(domain-tag || 0x00 || canonical-statement)
```

| Purpose | Domain tag |
|---|---|
| Attestation | `cairn-attestation-signature-v2` |
| Checkpoint | `cairn-checkpoint-signature-v2` |
| Key registration | `cairn-key-registration-v2` |

The digest is signed twice over the same bytes: ML-DSA-65 per FIPS 204 with an empty
context string, and Ed25519 per RFC 8032. Both signatures must verify. The envelope
stores the digest as `sha512:<unpadded base64url>` so a mismatch is reported before
any public-key operation runs.

The registry stores public keys only. A key is accepted after a proof of possession:
the caller supplies both public keys and both signatures over the registration
statement. Rotation retires the old key and revocation marks it untrusted. Rows are
never deleted. The `builder_key` table is the trust root for signature status, and
an `ADMIN` registration is an assertion by the operator, not an identity proof.

Checkpoints are signed outside the registry. The service builds the statement from
the stored head and count, never from request fields, so a client cannot checkpoint
a head that is not current. The checkpoint signature is verified and stored, and
verification compares the latest checkpoint with the current head. The checkpoint
requirement and its single opt-out are defined in [TRUST.md](TRUST.md).

## Concurrency and consistency

There is one writer path into a chain. Two appends to the same cairn must not both
read the same head and commit divergent successors. Cairn closes that race twice:

- `POST /api/v1/cairns/{id}/attestations` requires `If-Match` with the current ETag.
  A missing header is `428`, a stale value is `412` with the current ETag, and a
  malformed value is `400`.
- The append transaction loads the cairn, checks the expected version, writes the
  attestation, updates the head and count, and relies on the JPA `@Version` column
  and the unique `(cairn_id, seq_no)` constraint to reject a lost update.

The HTTP validator and the optimistic lock share one counter, so a precondition
that passes cannot be followed by a silently lost write. A conflict that reaches
the database is translated to `409`.

Creation uses a unique `(subject, subject_digest)` constraint. A concurrent create
that loses the race is reported as `409`, not as a duplicate row. Checkpoints use a
unique `(cairn_id, checkpoint_sequence)` constraint and a next-sequence check, so a
stale or duplicate submission is `409`.

The service assumes a single PostgreSQL primary. There is no leader election,
cross-region conflict handling or distributed lock.

## Error model

Every error is `application/problem+json` with `type`, `title`, `status`, `detail`,
`instance` and `correlationId`. Validation failures add an `errors[]` array.
Signature failures add `signatureStatus` and, where relevant, `keyId`.

Unexpected exceptions never expose their message. The fallback handler logs the
exception with the correlation id and returns a generic internal error. The same
correlation id appears in the request log, so a client report can be joined to the
server log without sending stack traces over the wire.

## Security

The API is stateless and bearer-only.

- Tokens are HS256 JWTs issued by the embedded client-credentials endpoint. The
  token TTL is 15 minutes, `iss` is validated, `sub` is the client id, and `roles`
  is expanded to authorities.
- Roles are flat and global: `READER`, `ATTESTOR`, `ADMIN`. `ADMIN` implies the
  other two at token conversion.
- The security chain permits health, info, OpenAPI and the token endpoint. All
  other routes require authentication. Fine-grained authorization is on the
  controller methods.
- Client secrets are compared in constant time. Unknown client and wrong secret
  produce the same response.
- CORS is disabled when no origins are configured. When origins are configured,
  only `GET`, `POST`, `HEAD` and `OPTIONS` are allowed, and credentials are not.
- The `prod` profile refuses to start with the published development secrets and
  requires a JWT secret of at least 32 bytes.
- TLS is terminated at a reverse proxy or ingress. Forwarded headers are trusted
  only when `CAIRN_TRUST_FORWARDED_HEADERS=true` is set behind a proxy the operator
  controls.

The embedded issuer exists so the service can run without an external identity
provider. A production deployment that already has an OIDC provider replaces it and
removes the client list.

## Observability

- Metrics are exposed at `/actuator/prometheus` for `ADMIN`. The registry-specific
  meters are `cairn.cairns.created`, `cairn.attestations.appended`,
  `cairn.chain.verifications` and `cairn.chain.verify.duration`, tagged by
  verification outcome. Micrometer exposes the counters with `_total` suffixes.
- Logs are ECS JSON on stdout by default. The correlation id is in every request log
  and every problem response.
- Tracing uses OpenTelemetry. OTLP export is off by default and sampling defaults to
  10 percent.
- Health exposes liveness and readiness groups. Readiness includes the database.

## Deployment

The repository ships a multi-stage Dockerfile (JDK build stage, JRE runtime stage,
unprivileged user, readiness healthcheck), a `docker-compose.yml` with PostgreSQL
and healthchecks, and a CI workflow that runs Maven verify, a PostgreSQL service
integration test and a container build.

The `local` profile uses in-memory H2 and is for development only. The `prod`
profile has no defaults for credentials and enables OTLP export by default.

Operational targets, failure modes, configuration variables and the runbook are in
[OPERATIONS.md](OPERATIONS.md).

## Invariants

These must hold for the service to remain a registry rather than a mutable database
with an audit trail:

1. A stored attestation's payload, signature JSON and note are never updated.
2. A cairn header is never updated after creation.
3. The registry never holds a private key and has no signing endpoint.
4. Signature status is evaluated against the key registry at read time, so a later
   revocation is visible without rewriting a row.
5. The sequence number is assigned by the registry after the builder signs, which is
   why it is absent from the attestation statement.
6. The chain format and the signature suite are versioned separately. A new suite
   needs a new identifier, not a silent replacement.
