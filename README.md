<p align="center"><img src="assets/brand/product.svg" alt="Cairn" width="64" height="64"></p>

# Cairn

Tamper-evident artifact provenance registry: immutable cairns, hash-chained
attestations, hybrid ML-DSA-65 + Ed25519 signatures, externally signed checkpoints.

[![Java 27](https://img.shields.io/badge/Java-27-orange)](pom.xml)
[![CI](https://github.com/Sifr-Dev/Cairn/actions/workflows/ci.yml/badge.svg)](https://github.com/Sifr-Dev/Cairn/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

**Current release:** 0.1.2 ([changelog](CHANGELOG.md))

**Languages:** English | [العربية](README.ar.md)

## What it is

Cairn is an HTTP service that records where a build artifact came from. A cairn is a
write-once header, made of a subject URI, the SHA-256 digest of the artifact, a media
type and a description, plus an append-only chain of attestations. Each attestation
names the builder, carries an arbitrary JSON predicate and one or more signature
envelopes, and hashes its own fields together with its predecessor's hash. The
registry recomputes the chain from the bytes it stored, so a modification is reported
at the exact link where it happened.

Attestations can carry a hybrid signature: a FIPS 204 ML-DSA-65 signature and an
RFC 8032 Ed25519 signature over a domain-separated SHA-512 digest of a canonical
statement. Builders register an identity and a pair of public keys (ML-DSA-65 and
Ed25519) with the registry. Verification reports chain integrity, signature status and
checkpoint status as separate answers.

Cairn is a registry. It is not a build system, a policy engine or a transparency log.

## The guarantee, and the one it does not make

Cairn guarantees that stored history is tamper-evident. If a row, a link, a head hash
or one of the header fields committed by the genesis hash (subject, digest or media
type) changes after it was written, verification recomputes the chain and reports the
failure with a sequence number. If a statement carries a registered hybrid signature,
both components must verify. If a checkpoint signed outside the registry matches the
current head, a rewrite of the whole chain becomes a head mismatch.

Cairn does not guarantee that an artifact is trustworthy. A verified signature proves
that a registered key signed a statement. It does not prove that the builder was
honest, that the key stayed where it was provisioned, or that the predicate is true.
It also cannot detect a full re-forge by an actor who can rewrite every row and the
recorded head, unless a checkpoint is kept outside the database and checked there.
The checkpoint requirement and its single opt-out are defined in
[docs/TRUST.md](docs/TRUST.md).

## Limits

- **No HSM or KMS integration.** Cairn stores public keys and verifies signatures. It
  has no PKCS#11, HSM or cloud KMS binding. Private key custody, signing and nonce
  generation stay with the producer.
- **No key generation.** The registry has no endpoint that creates, derives, imports
  or exports a private key, and no signing endpoint. Key registration requires a proof
  of possession over the registration statement.
- **Post-quantum scope is verification of ML-DSA-65 only.** One suite exists:
  `hybrid-ml-dsa-65+ed25519`. There is no ML-DSA key generation, no ML-DSA-44 or
  ML-DSA-87, no ML-KEM and no post-quantum transport. The implementation is the pinned
  Bouncy Castle 1.87 lightweight API; raising it is a deliberate change to the trust
  root.
- **No transparency log or independent witness.** There is no Rekor publication and no
  external Merkle log. A checkpoint is a signature, not a public log.
- **No identity binding.** Key registration is an operator assertion about a key, not
  OIDC, SPIFFE or keyless identity.
- **Description is metadata.** It is write-once through the API but is not part of the
  genesis hash, so verification does not cover it.
- **No multi-tenancy, per-subject authorization, deletion or retention controls.**
- **No benchmarks.** This README makes no latency or throughput claims.

## Quick start

Requires JDK 27, Maven 3.10, `curl` and `jq`. The `local` profile runs on in-memory H2
in PostgreSQL mode, so the walkthrough needs no external database.

Build and start the service in `LEGACY` trust mode. `LEGACY` is the migration window
that accepts the version 1 envelope used below. The default `STRICT` mode accepts only
the hybrid envelope described in [docs/TRUST.md](docs/TRUST.md), which needs a client
that signs the canonical statement.

```sh
mvn -q -DskipTests package
java -jar target/cairn-*.jar --spring.profiles.active=local --cairn.trust.mode=LEGACY
```

In another shell, mint a token and create a cairn. The development clients are listed
in `application.yml`; the `prod` profile refuses the development secrets.

```sh
TOKEN=$(curl -s -X POST http://127.0.0.1:8080/api/v1/auth/token \
  -H 'Content-Type: application/json' \
  -d '{"clientId":"cairn-attestor","clientSecret":"attestor-dev-secret"}' \
  | jq -r .accessToken)

CAIRN=$(curl -s -X POST http://127.0.0.1:8080/api/v1/cairns \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"subject":"pkg:maven/org.example/greeter@1.2.0",
       "subjectDigest":"sha256:1111111111111111111111111111111111111111111111111111111111111111",
       "mediaType":"application/vnd.oci.image.manifest.v1+json",
       "description":"release 1.2.0"}' \
  | jq -r .id)

echo "$CAIRN"
```

Append the first attestation with the create response's ETag (`"v0"`), then verify:

```sh
curl -s -X POST "http://127.0.0.1:8080/api/v1/cairns/$CAIRN/attestations" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -H 'If-Match: "v0"' \
  -d '{"kind":"BUILD","builder":"github://Sifr-Dev/Cairn/.github/workflows/ci.yml@refs/heads/main",
       "predicate":{"slsa":"1.0","invocation":{"id":"run-42"}},
       "signatures":[{"keyId":"ci-key-1","algorithm":"ed25519","value":"c2lnbmF0dXJl"}],
       "note":"built by CI"}' \
  | jq '{sequence, entryHash, signatureState}'

curl -s -X POST "http://127.0.0.1:8080/api/v1/cairns/$CAIRN/verify" \
  -H "Authorization: Bearer $TOKEN" \
  | jq '{outcome, entriesChecked, signatureState, trustState, checkpointState}'
```

The verify response is:

```json
{
  "outcome": "CHAIN_INTACT",
  "entriesChecked": 1,
  "signatureState": "LEGACY_UNVERIFIED",
  "trustState": "CHAIN_ONLY",
  "checkpointState": "CHECKPOINT_MISSING"
}
```

`CHAIN_INTACT` and a trusted builder are separate answers on purpose. The version 1
envelope is recorded and bound into the chain, but it is never verified and never makes
the cairn `TRUSTED`. The cairn ETag advances to `"v2"` after verification; repeating
`GET /api/v1/cairns/$CAIRN` with `If-None-Match: "v2"` returns `304`.

### Signed appends

Strict mode, the default, accepts only version 2 envelopes:

1. `POST /api/v1/builders` registers the identity (`ADMIN`).
2. `POST /api/v1/builders/{id}/keys` registers both public keys and both proof
   signatures over the registration statement (`ADMIN`).
3. Build the attestation statement with `SignaturePayload.attestationStatement`, sign
   its SHA-512 digest with the registered keys, and append the envelope carrying
   `suite`, `payloadDigest`, `mlDsa` and `ed25519` (`ATTESTOR`).

The registry never holds private keys and has no signing endpoint. For checkpoints,
`GET /api/v1/cairns/{id}/checkpoint` returns the next statement and digest to sign
offline; `POST /api/v1/cairns/{id}/checkpoints` verifies and stores the result.

### With PostgreSQL and containers

The repository ships a multi-stage Dockerfile and a `docker-compose.yml` with
PostgreSQL and healthchecks. Copy `.env.example` to `.env`, replace every value, and
start the compose file from the checkout root. The compose file runs the service under
the `prod` profile, which refuses to start with the development secrets
(`ProductionSafetyCheck`). The readiness probe is
`http://127.0.0.1:8080/actuator/health/readiness`.

### Roles

| Role | Can |
|---|---|
| `READER` | read cairns, chains, queries, builders, keys, checkpoint documents and actuator `info` |
| `ATTESTOR` | everything a reader can, plus create cairns, append attestations, submit checkpoints and run verification |
| `ADMIN` | everything an attestor can, plus register builders and keys, rotate and revoke keys, revoke cairns, read `/api/v1/admin/stats` and actuator metrics |

## API

| Method | Path | Required role | Notes |
|---|---|---|---|
| `POST` | `/api/v1/auth/token` | none | client credentials to 15 minute HS256 JWT |
| `POST` | `/api/v1/cairns` | ATTESTOR | `201`, `Location`, `ETag: "v0"` |
| `GET` | `/api/v1/cairns` | READER | filters `subject`, `digest`, `status`; `page`, `size` |
| `GET` | `/api/v1/cairns/{id}` | READER | full chain; supports `If-None-Match` |
| `GET` | `/api/v1/cairns/{id}/attestations` | READER | paginated chain |
| `POST` | `/api/v1/cairns/{id}/attestations` | ATTESTOR | requires `If-Match` and, in strict mode, a hybrid v2 envelope |
| `POST` | `/api/v1/cairns/{id}/verify` | ATTESTOR | recomputes chain, signatures and checkpoint; records the outcome |
| `GET` | `/api/v1/cairns/{id}/checkpoint` | READER | canonical next checkpoint statement and digest |
| `GET` | `/api/v1/cairns/{id}/checkpoints` | READER | stored checkpoints |
| `POST` | `/api/v1/cairns/{id}/checkpoints` | ATTESTOR | verifies and stores an externally signed checkpoint |
| `POST` | `/api/v1/cairns/{id}/revoke` | ADMIN | terminal; blocks further appends |
| `POST` | `/api/v1/builders` | ADMIN | register a builder identity |
| `POST` | `/api/v1/builders/{id}/keys` | ADMIN | register a key after verifying its proof of possession |
| `POST` | `/api/v1/builders/{id}/keys/{keyId}/rotate` | ADMIN | register a replacement and retire the old key |
| `POST` | `/api/v1/builders/{id}/keys/{keyId}/revoke` | ADMIN | revoke a key; statements carrying it become untrusted |
| `GET` | `/actuator/health`, `/actuator/info` | none | public probes |
| `GET` | `/actuator/prometheus`, `/actuator/metrics` | ADMIN | metrics scrape |
| `GET` | `/v3/api-docs`, `/swagger-ui/**` | none | OpenAPI 3 and Swagger UI |

Errors are `application/problem+json` with `type`, `title`, `status`, `detail`,
`instance` and `correlationId`, plus `errors[]` for validation failures. The committed
[`openapi.json`](openapi.json) is the full contract.

## Build and test

```sh
mvn -B clean verify
```

The build runs 191 unit and API tests, 3 Testcontainers integration tests against
`postgres:17-alpine`, and 1 PostgreSQL service test that skips without
`CAIRN_IT_PG_URL`. The current run and the per-class breakdown are in
[docs/VERIFICATION.md](docs/VERIFICATION.md).

## Documentation

- [Architecture](docs/ARCHITECTURE.md): runtime shape, request path, data model, chain
  format, concurrency, security and observability.
- [Trust layer](docs/TRUST.md): statements, keys, trust states, the checkpoint
  requirement and its single opt-out.
- [Threat model](docs/THREAT-MODEL.md): what is detected, what is not, and the residual
  risk of a full re-forge.
- [Verification](docs/VERIFICATION.md): test coverage, signature vectors and CI.
- [Operations](docs/OPERATIONS.md): targets, signals, failure modes, configuration and
  the runbook.
- [Security policy](SECURITY.md), [changelog](CHANGELOG.md) and [license](LICENSE).

Arabic editions: [README](README.ar.md), [architecture](docs/ar/ARCHITECTURE.md),
[trust](docs/ar/TRUST.md), [threat model](docs/ar/THREAT-MODEL.md),
[verification](docs/ar/VERIFICATION.md) and [operations](docs/ar/OPERATIONS.md).

<p align="center"><picture><source media="(prefers-color-scheme: light)" srcset="assets/brand/lockup-horizontal-light.svg"><img src="assets/brand/lockup-horizontal-dark.svg" alt="Sifr" width="240"></picture><br><sub><a href="https://sifr.is-a.dev/p/cairn/">Cairn</a> · part of <a href="https://sifr.is-a.dev">Sifr</a> · <a href="assets/brand/README.md">Brand assets</a></sub></p>

## License

MIT. Copyright (c) 2026 Mohamed Salahy. See [LICENSE](LICENSE).
