# Verification

**Languages:** English | [العربية](ar/VERIFICATION.md)

Run from a checkout with JDK 27 and Maven 3.10:

```sh
mvn -B clean verify
```

On my machine (JDK 27.0.1.1, Maven 3.10.0, Docker available):

```console
[INFO] Tests run: 191, Failures: 0, Errors: 0, Skipped: 0     # surefire: unit + MockMvc
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0       # failsafe: Testcontainers
[WARNING] Tests run: 1, Failures: 0, Errors: 0, Skipped: 1    # PostgresServiceIT, needs CAIRN_IT_PG_URL
[INFO] BUILD SUCCESS
```

`PostgresContainerIT` starts `postgres:17-alpine` through Testcontainers and runs its
three tests against it. `PostgresServiceIT` needs `CAIRN_IT_PG_URL`, `CAIRN_IT_PG_USER`
and `CAIRN_IT_PG_PASSWORD`, and skips when they are absent.

## Coverage by test class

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
| checkpoints, including the opt-out | 6 + 1 | `CheckpointApiTest`, `HybridTrustWithoutCheckpointApiTest` |
| security plumbing | 8 + 3 + 4 | `JwtAuthoritiesConverterTest`, `CorrelationIdFilterTest`, `ProductionSafetyCheckTest` |

## Signature vectors

The signature tests include two published NIST ACVP ML-DSA-65 `sigVer` cases
(`usnistgov/ACVP-Server`, tcId 43 and tcId 31) and RFC 8032 Ed25519 test 1. They are
stored in `src/test/resources/vectors/` with the note that explains where each value
comes from.

## CI

GitHub Actions runs the same `mvn verify` and adds the work the local machine cannot do:

- the `verify` job runs the unit and API tests plus the three Testcontainers tests
  against `postgres:17-alpine` with zero skips;
- the `postgres` job runs `PostgresServiceIT` against a PostgreSQL 17 service container;
- the `container` job builds the multi-stage image.

The CI badge on the README links to the latest run on `main`.
