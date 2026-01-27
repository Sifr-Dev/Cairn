# Verification

Run from a checkout with JDK 27 and Maven 3.10:

```sh
mvn -B verify
```

On my machine (JDK 27.0.1.1, Maven 3.10.0):

```console
[INFO] Tests run: 145, Failures: 0, Errors: 0, Skipped: 0     # surefire: unit + MockMvc
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 4       # failsafe: PostgreSQL ITs
[INFO] BUILD SUCCESS
```

The four skipped integration tests are `PostgresContainerIT` (3 tests,
Testcontainers) and `PostgresServiceIT` (1 test, environment-provided
PostgreSQL). Docker is not installed on my machine, so they skip locally; the
`local` profile run uses H2 in PostgreSQL mode with the same Flyway migration.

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
| security plumbing | 8 + 3 + 4 | `JwtAuthoritiesConverterTest`, `CorrelationIdFilterTest`, `ProductionSafetyCheckTest` |

## CI

GitHub Actions runs the same `mvn verify`, and adds the work the local machine
cannot do:

- the `verify` job runs the unit and API tests plus three Testcontainers tests
  against `postgres:17-alpine` with zero skips;
- the `postgres` job runs `PostgresServiceIT` against a PostgreSQL 17 service
  container;
- the `container` job builds the multi-stage image.

The latest run on `main` is
[46580235149](https://github.com/Sifr-Dev/Cairn/actions/runs/46580235149).
