# Verification

**Languages:** English | [العربية](ar/VERIFICATION.md)

Run from a checkout with JDK 27 and Maven 3.10:

```sh
mvn -B clean verify
```

The last run on the measurement host (JDK 27.0.1.1, Maven 3.10.0, Docker available)
produced:

```console
[INFO] Tests run: 191, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
[WARNING] Tests run: 1, Failures: 0, Errors: 0, Skipped: 1
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 1
[INFO] BUILD SUCCESS
```

The first line is surefire (unit and MockMvc tests). The second is
`PostgresContainerIT`, which starts `postgres:17-alpine` through Testcontainers and
runs three tests against it. The third is `PostgresServiceIT`, which needs
`CAIRN_IT_PG_URL`, `CAIRN_IT_PG_USER` and `CAIRN_IT_PG_PASSWORD` and skips when they
are absent. The fourth line is the failsafe summary.

That is 195 test methods in total: 194 run and 1 skipped on a machine without a
PostgreSQL service URL.

## Coverage by test class

| Area | Tests | Class |
|---|---|---|
| canonical JSON and hashing | 9 + 13 | `CanonicalJsonTest`, `ChainHasherTest` |
| chain integrity and tampering | 12 | `ChainVerifierTest` |
| ETag semantics | 7 | `ETagsTest` |
| HTTP contract (CRUD, 304, 412, 428, 400, 405, 415, 413) | 16 | `CairnCrudApiTest` |
| append, verify and revoke behaviour | 12 | `AttestationChainApiTest` |
| queries and pagination | 7 | `CairnQueryApiTest` |
| authorisation matrix and 401/403 | 11 | `SecurityMatrixTest` |
| token issuance and decoding | 6 | `TokenApiTest` |
| rate limiting | 3 | `RateLimitTest` |
| CORS | 2 | `CorsTest` |
| actuator, metrics and tracing | 6 | `ActuatorTest` |
| OpenAPI contract | 3 | `OpenApiContractTest` |
| persistence, uniqueness and optimistic locking | 8 | `CairnRepositoryTest` |
| service behaviour | 15 | `CairnServiceTest` |
| hybrid signature verification | 10 + 4 + 8 | `HybridSignatureVerifierTest`, `HybridSignatureVectorsTest`, `HybridAttestationApiTest` |
| statements and envelopes | 4 + 8 | `SignaturePayloadTest`, `SignatureEnvelopeTest` |
| builders and key lifecycle | 5 | `BuilderApiTest` |
| checkpoints and trust states | 6 + 1 | `CheckpointApiTest`, `HybridTrustWithoutCheckpointApiTest` |
| security plumbing | 8 + 3 + 4 | `JwtAuthoritiesConverterTest`, `CorrelationIdFilterTest`, `ProductionSafetyCheckTest` |

## Signature vectors

The signature tests include two published NIST ACVP ML-DSA-65 `sigVer` cases
(`usnistgov/ACVP-Server`, tcId 43 and tcId 31) and RFC 8032 Ed25519 test 1. They are
stored in `src/test/resources/vectors/` with a note that explains where each value
comes from.

The ACVP cases use a non-empty FIPS 204 context, so the vector test calls the
context-aware verification overload. Cairn's own statements always use the empty
context.

## Test profiles

The default test profile uses H2 2.5 in PostgreSQL mode against the same Flyway
migrations as production. That catches schema and SQL regressions, not planner
behaviour, concurrency semantics or extension-specific features. The PostgreSQL
integration tests cover the schema and the chain against a real server, not load.

`PostgresContainerIT` is in the normal failsafe run and needs Docker. `PostgresServiceIT`
is opt-in through environment variables and is run by the CI `postgres` job against a
PostgreSQL 17 service container.

## CI

GitHub Actions runs the same `mvn verify` and adds the work the local machine cannot
do:

- the `verify` job runs the unit and API tests plus the three Testcontainers tests
  against `postgres:17-alpine` with zero skips;
- the `postgres` job runs `PostgresServiceIT` against a PostgreSQL 17 service container;
- the `container` job builds the multi-stage image.

The CI badge on the README links to the latest run on `main`.
