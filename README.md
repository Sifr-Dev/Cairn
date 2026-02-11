<img src="assets/negative-mark.svg" alt="Negative" width="64" />

# Cairn

Tamper-evident artifact provenance registry: immutable cairns, hash-chained attestations, hybrid ML-DSA-65 + Ed25519 signatures, verifiable offline.

[![Java 27](https://img.shields.io/badge/Java-27-orange)](pom.xml)
[![CI](https://github.com/Sifr-Dev/Cairn/actions/workflows/ci.yml/badge.svg)](https://github.com/Sifr-Dev/Cairn/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

**Languages:** English | [العربية](README.ar.md)

Negative — SIFR Engineering Renaissance

## What it is

Cairn is an HTTP service that records where a build artifact came from. A cairn is an
immutable header — a subject URI and the SHA-256 digest of the artifact — plus an
append-only sequence of attestations: who built it, from which inputs, with which
signature envelopes, and what a verifier concluded. Every attestation hashes its own
fields together with its predecessor's hash, so the registry can recompute the whole
chain from stored bytes and point at the exact link that no longer matches.

Attestations can carry a hybrid signature: a FIPS 204 ML-DSA-65 signature and an
RFC 8032 Ed25519 signature over a domain-separated SHA-512 digest of the canonical
statement. Builders register an identity and a public key pair with the registry, and
verification reports chain integrity and signer trust separately.

It is a registry, not a build system and not a transparency log. It stores evidence
and makes modification detectable; it does not execute builds and it does not publish
to a public append-only log.

## Current capabilities

Everything below is implemented in this repository and has a test or command that
exercises it.

- **Immutable cairn headers.** Subject (any URI: `pkg:`, `oci://`, `git+https://`),
  content digest, media type and description are write-once. A genesis hash commits to
  them, so editing a header invalidates the chain.
  `CairnController#create`, `ChainHasher#genesisHash`, `ChainVerifierTest#headerTamperingIsDetected`.
- **Append-only hash chain.** Attestations carry builder, arbitrary JSON predicate,
  signature envelopes and a note. `entryHash = SHA-256(framed(cairnId, seq, kind,
  builder, payloadDigest, signaturesJson, note, prevHash))`, where the pre-image is
  length-prefixed so field values cannot be shifted across delimiters.
  `ChainHasherTest` (13 tests), `ChainVerifierTest` (12 tests).
- **Tamper detection from stored bytes.** Verification re-hashes the stored payload
  text, recomputes every entry hash, checks sequence continuity, predecessor linkage,
  the recorded head and the recorded count. The API test edits the row with SQL and
  proves the next verification returns `CHAIN_BROKEN` with `PAYLOAD_DIGEST_MISMATCH`.
  `AttestationChainApiTest#outOfBandPayloadEditIsDetectedAndBlocksFurtherAppends`,
  `CairnServiceTest#verifyDetectsDirectPayloadTampering`.
- **Builder identities and hybrid keys.** A builder registers a name and, for each key,
  an ML-DSA-65 and an Ed25519 public key plus a proof of possession: both signatures
  over the domain-separated registration statement. Keys are `ACTIVE`, `RETIRED` after
  a rotation or `REVOKED`, and rows are never deleted, so the history of trust
  decisions stays inspectable. `BuilderApiTest` (5 tests),
  `HybridAttestationApiTest#rotationRetiresOldKeyWhileHistoricalSignaturesStayValid`.
- **Verified hybrid signatures.** Version 2 envelopes name their suite, the SHA-512
  digest they cover and both signatures. On append the registry recomputes the
  statement digest, compares it with the signed digest and verifies both signatures
  against the registered key; on read each entry reports `SIGNATURE_VERIFIED`,
  `SIGNATURE_PARTIAL`, `SIGNATURE_INVALID`, `LEGACY_UNVERIFIED` or `UNSIGNED`. A hybrid
  envelope missing a component, or naming a suite this build does not implement, is a
  signature failure (`422` with `STRIPPED_HYBRID` or `UNKNOWN_ALGORITHM`).
  `HybridSignatureVerifierTest` (10), `HybridSignatureVectorsTest` (4),
  `HybridAttestationApiTest` (8).
- **Strict trust mode.** The default refuses unsigned and legacy v1 appends.
  `cairn.trust.mode=LEGACY` is the explicit migration window for existing producers,
  and a legacy row is still never reported as verified.
  `HybridAttestationApiTest#unsignedAndLegacyAppendsAreRejectedInStrictMode`.
- **Externally signed checkpoints.** `GET .../checkpoint` returns the canonical
  statement and digest of the next checkpoint; `POST .../checkpoints` verifies a hybrid
  signature over it and records it. A cairn is `TRUSTED` only when its signatures
  verify and the latest checkpoint matches the current head; otherwise the state is
  `CHAIN_ONLY` or an explicit distrust state. `CheckpointApiTest` (6),
  `SignaturePayloadTest` (4), `SignatureEnvelopeTest` (8).
- **Conditional writes and reads.** `POST .../attestations` requires `If-Match` with
  the cairn's current ETag (`428` when missing, `412` plus the current ETag when stale,
  `400` when malformed). `GET` supports `If-None-Match` and returns `304`. The ETag is
  derived from the JPA `@Version` column, so the conditional request and the optimistic
  lock share one counter. `AttestationChainApiTest`, `ETagsTest`.
- **Queries.** Filter by `subject`, `digest` and `status`, conjunctively; pagination is
  stable (`created_at DESC, id DESC`) and reports `totalItems`, `totalPages`, `hasNext`
  and `X-Total-Count`. `CairnQueryApiTest`, `CairnRepositoryTest#paginationIsStableAcrossPages`.
- **PostgreSQL in production, H2 in tests.** Flyway owns the schema
  (`V1__initial_schema.sql` for the chain, `V2__trusted_provenance.sql` for builders,
  keys, checkpoints and the trust columns); the same DDL runs on PostgreSQL 17 and
  H2 2.5 in PostgreSQL mode, and Hibernate validates it on startup in both. Unique
  `(subject, subject_digest)` and `(cairn_id, seq_no)` constraints, status/digest/
  created-at indexes, `@Version` optimistic locking, and audit columns
  (`created_by/at`, `updated_at`, `last_verified_by/at`, `revocation_reason`).
- **JWT bearer auth with a tested matrix.** Roles `READER`, `ATTESTOR`, `ADMIN`;
  `ADMIN` implies the others at token-conversion time. URL rules protect actuator and
  docs; `@PreAuthorize` sits on every controller method.
  `SecurityMatrixTest` (11 tests), `TokenApiTest` (6), `JwtAuthoritiesConverterTest` (8).
- **RFC 7807 everywhere.** Validation failures carry a `errors[]` extension;
  security-filter responses (401/403/429) are problem+json too; internal exception text
  is never returned. Every problem document carries `correlationId`.
  `CairnCrudApiTest`, `ApiExceptionHandler`.
- **Operational surface.** Actuator `health` (with liveness/readiness groups), `info`
  (chain format), `prometheus` and `metrics` (admin only). Custom meters:
  `cairn.chain.verifications`, `cairn.chain.verify.duration`,
  `cairn.attestations.appended`, `cairn.cairns.created`. ECS JSON console logs with
  an `X-Request-Id` → MDC correlation id; OpenTelemetry tracing through
  `spring-boot-starter-opentelemetry`, OTLP export off unless enabled.
  `ActuatorTest`, `CorrelationIdFilterTest`.
- **Contract-first documentation.** springdoc generates OpenAPI 3; `openapi.json` is
  committed and `OpenApiContractTest` fails when the generated route set differs.
  Swagger UI is served at `/swagger-ui/index.html`.
- **Packaging.** Multi-stage Dockerfile (JDK build → JRE runtime, unprivileged user,
  readiness healthcheck), `docker-compose.yml` with PostgreSQL and service
  healthchecks, and a CI workflow that runs Maven verify, a PostgreSQL-service
  integration job and a container build.

## Quick start

Requires JDK 27 and Maven 3.10. The default production datasource is PostgreSQL; for a
zero-dependency run use the `local` profile, which uses H2 in PostgreSQL mode. The walk
through below runs in `LEGACY` trust mode, the migration window that still accepts the
version 1 envelope shown here; the default `STRICT` mode requires the hybrid signature
described under [Signed appends](#signed-appends).

```sh
mvn -q -DskipTests package
java -jar target/cairn.jar --spring.profiles.active=local --cairn.trust.mode=LEGACY
```

In another shell, mint a token and create a cairn. The development clients are listed
in `application.yml`; they are rejected by the `prod` profile.

```sh
TOKEN=$(curl -s -X POST http://127.0.0.1:8080/api/v1/auth/token \
  -H 'Content-Type: application/json' \
  -d '{"clientId":"cairn-attestor","clientSecret":"attestor-dev-secret"}' \
  | jq -r .accessToken)

curl -s -X POST http://127.0.0.1:8080/api/v1/cairns \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"subject":"pkg:maven/org.example/greeter@1.2.0",
       "subjectDigest":"sha256:1111111111111111111111111111111111111111111111111111111111111111",
       "mediaType":"application/vnd.oci.image.manifest.v1+json",
       "description":"release 1.2.0"}'
```

Real response from this machine (abridged):

```json
{
  "id": "7fce6d34-2c57-4d54-a0c6-5502675d8d82",
  "status": "UNVERIFIED",
  "genesisHash": "28848e5092137b3d3402025d13d4d6f8968172c05105c4a48a7fa50e9d8ee0eb",
  "headHash": "28848e5092137b3d3402025d13d4d6f8968172c05105c4a48a7fa50e9d8ee0eb",
  "attestationCount": 0,
  "version": 0
}
```

Append the first attestation with the `ETag` from the create response, then verify:

```sh
CAIRN=7fce6d34-2c57-4d54-a0c6-5502675d8d82

curl -s -X POST "http://127.0.0.1:8080/api/v1/cairns/$CAIRN/attestations" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -H 'If-Match: "v0"' \
  -d '{"kind":"BUILD","builder":"github://Sifr-Dev/Cairn/.github/workflows/ci.yml@refs/heads/main",
       "predicate":{"slsa":"1.0","invocation":{"id":"run-42"}},
       "signatures":[{"keyId":"ci-key-1","algorithm":"ed25519","value":"c2lnbmF0dXJl"}],
       "note":"built by CI"}'

curl -s -X POST "http://127.0.0.1:8080/api/v1/cairns/$CAIRN/verify" \
  -H "Authorization: Bearer $TOKEN"
```

The verify response is
`{"outcome":"CHAIN_INTACT","entriesChecked":1,"failures":[],"signatureState":"LEGACY_UNVERIFIED","trustState":"CHAIN_ONLY","status":"CHAIN_INTACT", ...}`
and the cairn ETag advances to `"v2"`. Repeating `GET /api/v1/cairns/$CAIRN` with
`If-None-Match: "v2"` returns `304`.

"Chain intact" and "signed by a trusted builder" are separate answers on purpose. The
version 1 envelope above is recorded and bound into the chain, but it is never verified
and never makes the cairn `TRUSTED`.

### Signed appends

Strict mode, the default, accepts only version 2 envelopes:

1. `POST /api/v1/builders` registers the identity (ADMIN).
2. `POST /api/v1/builders/{id}/keys` registers both public keys and both proof
   signatures over the registration statement (ADMIN). The statement and digest are
   defined by `SignaturePayload.keyRegistrationStatement`.
3. Build the attestation statement with `SignaturePayload.attestationStatement`, sign
   its SHA-512 digest with the registered keys, and append the envelope carrying
   `suite`, `payloadDigest`, `mlDsa` and `ed25519` (ATTESTOR).

The registry never holds private keys and has no signing endpoint. For checkpoints,
`GET /api/v1/cairns/{id}/checkpoint` returns the next statement and digest to sign
offline; `POST /api/v1/cairns/{id}/checkpoints` verifies and stores the result. The
exact statement formats, envelope fields and trust states are in
[`docs/TRUST.md`](docs/TRUST.md).

### With PostgreSQL and containers

```sh
cp .env.example .env        # replace every value
docker compose up --build
curl -fsS http://127.0.0.1:8080/actuator/health/readiness
```

The compose file runs the service under the `prod` profile, which refuses to start with
the development secrets (`ProductionSafetyCheck`, `ProductionSafetyCheckTest`).

### Roles

| Role | Can |
|---|---|
| `READER` | read cairns, chains, queries, builders and keys, checkpoint documents, actuator `info` |
| `ATTESTOR` | everything a reader can, plus create cairns, append attestations, submit checkpoints, run verification |
| `ADMIN` | everything an attestor can, plus register builders and keys, rotate and revoke keys, revoke cairns, read `/api/v1/admin/stats` and actuator metrics |

## API

| Method | Path | Required role | Notes |
|---|---|---|---|
| `POST` | `/api/v1/auth/token` | — | client credentials → 15 min HS256 JWT |
| `POST` | `/api/v1/cairns` | ATTESTOR | `201`, `Location`, `ETag: "v0"` |
| `GET` | `/api/v1/cairns` | READER | filters `subject`, `digest`, `status`; `page`, `size` |
| `GET` | `/api/v1/cairns/{id}` | READER | full chain; supports `If-None-Match` |
| `GET` | `/api/v1/cairns/{id}/attestations` | READER | paginated chain |
| `GET` | `/api/v1/cairns/{id}/attestations/{sequence}` | READER | one link |
| `POST` | `/api/v1/cairns/{id}/attestations` | ATTESTOR | requires `If-Match` and, in strict mode, a hybrid v2 envelope |
| `POST` | `/api/v1/cairns/{id}/verify` | ATTESTOR | recomputes chain, signatures and checkpoint; records the outcome |
| `GET` | `/api/v1/cairns/{id}/checkpoint` | READER | canonical next checkpoint statement and digest |
| `GET` | `/api/v1/cairns/{id}/checkpoints` | READER | stored checkpoints |
| `POST` | `/api/v1/cairns/{id}/checkpoints` | ATTESTOR | verifies and stores an externally signed checkpoint |
| `POST` | `/api/v1/cairns/{id}/revoke` | ADMIN | terminal; blocks further appends |
| `POST` | `/api/v1/builders` | ADMIN | register a builder identity |
| `GET` | `/api/v1/builders`, `/api/v1/builders/{id}` | READER | list or read builder identities |
| `GET` | `/api/v1/builders/{id}/keys` | READER | registered keys, including retired and revoked |
| `POST` | `/api/v1/builders/{id}/keys` | ADMIN | register a key after verifying its proof of possession |
| `POST` | `/api/v1/builders/{id}/keys/{keyId}/rotate` | ADMIN | register a replacement and retire the old key |
| `POST` | `/api/v1/builders/{id}/keys/{keyId}/revoke` | ADMIN | revoke a key; statements carrying it become untrusted |
| `GET` | `/api/v1/admin/stats` | ADMIN | counts by status |
| `GET` | `/actuator/health`, `/actuator/info` | — | public probes |
| `GET` | `/actuator/prometheus`, `/actuator/metrics` | ADMIN | scrape/metrics |
| `GET` | `/v3/api-docs`, `/swagger-ui/**` | — | OpenAPI 3 and UI |

Errors are `application/problem+json` with `type`, `title`, `status`, `detail`,
`instance` and `correlationId` (plus `errors[]` for validation failures).

## Verification

Run on this machine, JDK 27.0.1.1 (Arch OpenJDK), Maven 3.10.0, Docker available:

```sh
$ mvn -B clean verify
...
[INFO] Tests run: 190, Failures: 0, Errors: 0, Skipped: 0     # surefire: unit + MockMvc
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0       # failsafe: Testcontainers
[WARNING] Tests run: 1, Failures: 0, Errors: 0, Skipped: 1    # PostgresServiceIT, needs CAIRN_IT_PG_URL
[INFO] BUILD SUCCESS
```

Coverage of the required areas, by test class:

| Area | Tests | Class |
|---|---|---|
| canonical JSON and hashing | 9 + 13 | `CanonicalJsonTest`, `ChainHasherTest` |
| chain integrity and tampering | 12 | `ChainVerifierTest` |
| ETag semantics | 7 | `ETagsTest` |
| HTTP contract (CRUD, 304, 412, 428, 400, 405, 415, 413) | 16 | `CairnCrudApiTest` |
| append/verify/revoke behaviour | 12 | `AttestationChainApiTest` |
| queries and pagination | 7 | `CairnQueryApiTest` |
| authorisation matrix and 401/403 | 11 | `SecurityMatrixTest` |
| token issuance and decoding | 6 | `TokenApiTest` |
| rate limiting | 3 | `RateLimitTest` |
| CORS | 2 | `CorsTest` |
| actuator, metrics, tracing | 6 | `ActuatorTest` |
| OpenAPI contract | 3 | `OpenApiContractTest` |
| persistence, uniqueness, optimistic locking | 8 | `CairnRepositoryTest` |
| service behaviour | 15 | `CairnServiceTest` |
| hybrid signature verification | 10 + 4 + 8 | `HybridSignatureVerifierTest`, `HybridSignatureVectorsTest`, `HybridAttestationApiTest` |
| statements and envelopes | 4 + 8 | `SignaturePayloadTest`, `SignatureEnvelopeTest` |
| builders and key lifecycle | 5 | `BuilderApiTest` |
| checkpoints | 6 | `CheckpointApiTest` |
| security plumbing | 8 + 3 + 4 | `JwtAuthoritiesConverterTest`, `CorrelationIdFilterTest`, `ProductionSafetyCheckTest` |

The three Testcontainers tests ran against `postgres:17-alpine`. `PostgresServiceIT` is
skipped unless `CAIRN_IT_PG_URL` is set; run against a local `postgres:17-alpine`
instance it passes as well, which is what the `postgres` CI job does. The `verify` CI
job runs the same `mvn -B clean verify` and exercises the container tests on a runner
with Docker.

The signature tests include two published NIST ACVP ML-DSA-65 `sigVer` cases
(`usnistgov/ACVP-Server`, tcId 43 and tcId 31) and RFC 8032 Ed25519 test 1.

## Architecture

```
dev.sifr.cairn
├── domain/       canonical JSON, chain hashing, signature statements, verification
├── persistence/  cairn, attestation, builder, key and checkpoint entities; repositories
├── service/      use cases: create, append, verify, revoke, builders, keys, checkpoints
├── api/          controllers, DTOs, RFC 7807 exception handler, problem writer
├── security/     JWT authorities, issuer, entry point, rate limiter, correlation id
├── config/       security chain, CORS, OpenAPI, properties, production guard
└── observability/metrics and info contributor
```

**Chain format.** For entry *n*: `prevHash(n) = entryHash(n-1)`, with
`entryHash(0) = genesisHash = SHA-256(cairn header)`. The hash pre-image is
newline-separated and length-prefixed (`name:<utf8 byte length>:<value>`), with a null
marker distinct from the empty string. Payloads are canonicalised (sorted keys,
normalised numbers, minimal escaping) before hashing, and the canonical text — not a
re-serialised object — is what is stored and verified. Signature order is part of the
hash.

**Why the ETag is the version.** Both conditional requests and optimistic locking need
a validator that changes on every state transition. Using the JPA `@Version` counter
for both removes a class of bugs where the HTTP precondition passes but the database
write is lost.

**Why append requires If-Match.** Two producers appending to the same cairn without a
precondition can silently fork the producer's view of history. Requiring the current
ETag makes the second writer's conflict explicit (`412`) instead of implicit.

**Why the signature layer has its own version.** Entry hashes stay `cairn-chain-v1`, so
existing chains and offline verifiers keep working. Signatures are versioned apart:
version 1 envelopes are parsed for old rows and never verified, while version 2 names
its suite, signs a domain-separated SHA-512 digest of a canonical statement and carries
both hybrid components. The digest is stored as `sha512:<base64url>` in the envelope, so
a mismatch is reported before any public-key operation runs.

More detail: [`docs/TRUST.md`](docs/TRUST.md) (signature statements, keys, checkpoints
and trust states), [`docs/OPERATIONS.md`](docs/OPERATIONS.md) (SLOs, failure modes,
runbook) and [`docs/THREAT-MODEL.md`](docs/THREAT-MODEL.md) (what the chain proves and
what it does not). Arabic editions: [`docs/ar/TRUST.md`](docs/ar/TRUST.md),
[`docs/ar/OPERATIONS.md`](docs/ar/OPERATIONS.md) and
[`docs/ar/THREAT-MODEL.md`](docs/ar/THREAT-MODEL.md).

## Limitations

These are real, not roadmap items disguised as caveats.

1. **Trust ends at the registered keys.** Verification proves that a statement was
   signed by a key an `ADMIN` registered for that builder, that both components verify
   and that the key was active when the statement was made. It cannot prove that the
   builder was honest, that the key stayed where it was provisioned, or that the
   predicate describes what really happened. Registration is a proof of possession, not
   an identity proof: builders are operator-asserted and there is no keyless or OIDC
   binding.
2. **A full re-forge is not detectable by hash chaining alone.** An actor who can
   rewrite every attestation, the count and the head hash can produce a self-consistent
   chain. `ChainVerifierTest#fullyReforgedChainIsInternallyConsistent` documents this
   deliberately. The checkpoint layer is the mitigation: an externally signed checkpoint
   turns a re-forge into a head mismatch, but only if the verifier keeps that checkpoint
   outside the database and checks it there. Without a checkpoint a cairn never reports
   `TRUSTED`.
3. **The embedded issuer is for self-contained operation.** HS256 tokens are minted by
   the service from configured client secrets. That is convenient for demos and tests
   but a production deployment should use an external OIDC provider with asymmetric
   keys; the token endpoint and client list would then be removed.
4. **Rate limiting is per instance and in memory.** Buckets reset on restart and N
   replicas allow N times the configured rate. It is admission control, not a quota.
5. **No multi-tenancy or per-subject authorisation.** Any attestor may append to any
   cairn, and any reader may read everything. There are no ownership or namespace
   boundaries.
6. **No deletion or retention controls.** Revocation is a status, not an erasure;
   payloads may contain sensitive metadata and there is no redaction path. Payloads are
   capped at 64 KiB canonical size.
7. **H2 is not PostgreSQL.** The test profile uses H2 in PostgreSQL mode against the
   same DDL, which catches schema and SQL regressions but not planner behaviour,
   concurrency semantics or extension-specific features. The PostgreSQL integration
   tests cover the schema and chain on a real server, not load.
8. **No benchmarks were run.** This README makes no latency or throughput claims.
9. **Single-region, single-writer service.** There is no replication, leader election or
   cross-region conflict handling; correctness relies on one PostgreSQL primary.
10. **ML-DSA comes from a pinned dependency.** Verification uses the Bouncy Castle 1.87
    lightweight API. Raising that version is a deliberate change to the trust root, and
    the registry only verifies: deterministic and hedged signatures are both accepted,
    because FIPS 204 permits either.

## Roadmap (NOT IMPLEMENTED)

None of the following exists in this repository today:

- cosign, sigstore keyless or SPIFFE identity binding for builder keys;
- publication to an append-only log with independent witnesses (Rekor, an external
  Merkle log);
- OpenID Connect discovery and asymmetric key support for the resource server;
- distributed rate limiting (Redis or gateway-level);
- per-subject authorization scopes and tenant isolation;
- retention, redaction and legal-hold policies;
- a transparency-log publication adapter (Rekor or an internal log);
- load, soak and failure-injection benchmarks;
- Kubernetes manifests or Helm charts.

## License

MIT — see [LICENSE](LICENSE).
