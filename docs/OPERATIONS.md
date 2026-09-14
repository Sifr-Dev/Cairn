# Operations

**Languages:** English | [العربية](ar/OPERATIONS.md)

This document is written for whoever is on call for a Cairn deployment. It is
specific about what is implemented and what is only a recommendation.

## Service level objectives

These are targets, not measured results. No load test has been run against this
service. See the limits in [ARCHITECTURE.md](ARCHITECTURE.md).

| SLI | Objective | Measurement |
|---|---|---|
| Availability of reads (`GET /api/v1/cairns*`) | 99.9% of requests non-5xx over 30 days | `http_server_requests_seconds_count{status=~"5.."}` divided by total |
| Availability of appends | 99.5% non-5xx, excluding client 4xx | same, filtered to `POST /api/v1/cairns/**` |
| Read latency | p99 under 150 ms at 50 requests per second per instance | `http_server_requests_seconds` histogram |
| Append latency | p99 under 300 ms at 20 requests per second per instance | same, POST routes |
| Verification latency | p99 under 1 second for chains up to 10,000 entries | `cairn_chain_verify_duration_seconds` |
| Integrity alarm | zero tolerated `outcome="chain_broken"` events without a matching operator action | `cairn_chain_verify_duration_seconds_count{outcome="chain_broken"}` |

Error budget policy: if the 30-day append budget is exhausted, freeze non-urgent
schema changes and prioritise the failure mode that consumed it.

## Signals

- **Metrics** (`/actuator/prometheus`, `ADMIN` only):
  - `http_server_requests_seconds`: latency and status by route.
  - `cairn_chain_verifications_total`: verification runs.
  - `cairn_chain_verify_duration_seconds{outcome}`: verification cost, with `outcome`
    one of `chain_intact`, `chain_broken`, `empty` or `error`.
  - `cairn_attestations_appended_total`, `cairn_cairns_total`: write volume.
    Micrometer drops the `created` suffix in Prometheus exposition.
  - `hikaricp_connections_*`: pool saturation. `jvm_*`: heap and GC.
- **Logs**: ECS JSON on stdout (`CAIRN_LOG_FORMAT=ecs`). Every request log and every
  problem response carries `correlationId` from `X-Request-Id`, validated to
  `[A-Za-z0-9._-]{8,64}` and otherwise regenerated. Join logs to traces by trace id.
- **Traces**: OpenTelemetry through `spring-boot-starter-opentelemetry`. Export is off
  by default; set `CAIRN_OTLP_ENABLED=true` and `OTEL_EXPORTER_OTLP_ENDPOINT`.
  Sampling defaults to 10 percent (`CAIRN_TRACE_SAMPLE`).
- **Health**: `/actuator/health/liveness` and `/actuator/health/readiness`. Readiness
  includes the database. `show-details` is `never` in the `prod` profile.

## Failure modes

| Failure | Symptom | Detection | Response |
|---|---|---|---|
| Database unreachable | readiness DOWN, appends 500, reads 500 | readiness probe, `hikaricp_connections_acquire_seconds` | fail over the primary; the service holds no local state to reconcile |
| Connection pool exhausted | p99 climb, `connection-timeout` errors | `hikaricp_connections_pending` above zero | raise `CAIRN_DB_POOL_SIZE` only after checking query latency; otherwise scale replicas |
| Verification reports `CHAIN_BROKEN` | 200 response with failures, cairn status `FAILED` | alert on any `outcome="chain_broken"` | treat as an integrity incident: stop appends to that cairn, snapshot the row and its audit trail, do not repair hashes |
| Verification reports distrusted evidence | `signatureState=SIGNATURE_INVALID` or a checkpoint state other than `CHECKPOINT_VERIFIED`, status `FAILED` | `signatureFailures[]` in the verify response | check whether a key was revoked or a checkpoint is stale before touching the database; both are ordinary states, not corruption |
| Append rejected with `422` | `signatureStatus` explains why (`STRIPPED_HYBRID`, `UNKNOWN_ALGORITHM`, `INVALID_ML_DSA`, `REVOKED_KEY`, `KEY_RETIRED`, `PAYLOAD_DIGEST_MISMATCH`) | client error rate on POST attestations | the producer is signing the wrong statement, has a stale key or is not signing at all; the registry is not misbehaving |
| Concurrent append conflict | 412 on `If-Match`, or 409 on optimistic lock race | client error rate on POST attestations | expected under contention; clients re-read the ETag and retry. A sustained spike means a producer is not honoring ETags |
| Revoked cairn receiving appends | 409 `invalid-state` | client error rate | expected; producers must stop after revocation |
| Rate limiter saturation | 429 with `Retry-After` | 429 rate by principal | per instance by design; scale out or move limiting to the gateway |
| JWT secret rotation | all requests 401 after deploy | 401 spike right after rollout | rotate issuer and verifiers together; tokens live 15 minutes |
| Disk full on PostgreSQL | writes fail, reads can still succeed | database alerts | free space; WAL growth is the usual cause |
| Slow verification on a very long chain | `cairn_chain_verify_duration_seconds` high | metric | verification is O(n) and runs synchronously; cap chain length operationally or move to async for outlier cairns |

## Runbook

Check the service:

```sh
curl -fsS http://HOST:8080/actuator/health/readiness
curl -fsS -H "Authorization: Bearer $ADMIN_TOKEN" http://HOST:8080/actuator/prometheus | \
  grep -E 'cairn_chain_verifications_total|cairn_attestations_appended_total'
```

Investigate one cairn after an integrity alert:

```sh
curl -s -H "Authorization: Bearer $TOKEN" http://HOST:8080/api/v1/cairns/$ID | jq
curl -s -X POST -H "Authorization: Bearer $TOKEN" http://HOST:8080/api/v1/cairns/$ID/verify | jq
```

Before any manual database intervention, snapshot the affected rows:

```sql
SELECT * FROM cairn WHERE id = :id;
SELECT * FROM attestation WHERE cairn_id = :id ORDER BY seq_no;
```

Never update `payload_json`, `entry_hash` or `head_hash` to make verification pass.
A failed verification is the product working; rewriting it destroys the evidence.

Backups: use `pg_dump` or physical backups of the whole database. Restoring a partial
table breaks the foreign-key and unique constraints; restore the database as a unit.
Flyway migrations are forward-only and there are no down migrations, so a rollback is a
restore, not a schema downgrade.

## Capacity

- Reads are single-row lookups plus one ordered scan of `attestation` by
  `(cairn_id, seq_no)`. The indexes in the Flyway migrations cover these paths.
- Verification is O(n) SHA-256 work in the request thread plus two public-key
  operations per signed entry and one for the latest checkpoint. ML-DSA-65 verification
  is the expensive part, so a fully signed chain costs more than a legacy one. Payload
  size (64 KiB per predicate) does not bound it; entry count does.
- `GET /cairns/{id}` returns the entire chain. A cairn with thousands of attestations
  produces a large response; use the paginated `/attestations` endpoint for large chains
  and treat this as a known API limitation.
- The service is stateless apart from the in-memory rate limiter, so horizontal scaling
  is safe for correctness. Remember that rate limits multiply per replica.

## Security operations

- **Secrets**: `CAIRN_JWT_SECRET` (32 bytes or more), client secrets and the database
  password. The `prod` profile fails fast if the published development values are still
  in use.
- **Builder keys**: the registry stores public keys only. Private keys, signing and
  nonce generation stay with the producer. Register a key with a proof of possession
  (`POST /api/v1/builders/{id}/keys`), rotate through the rotate endpoint so the old key
  becomes `RETIRED` rather than deleted, and revoke a key when it is compromised or suspected:
  every statement carrying it is then reported `REVOKED_KEY` without rewriting a row.
- **Trust mode**: `cairn.trust.mode` is `STRICT` by default. Use `LEGACY` only as a
  bounded migration window for producers that still send version 1 envelopes. It never
  makes such a row verified.
- **Checkpoints**: keep the checkpoint key outside the registry and store the signed
  checkpoint where the registry cannot rewrite it. A checkpoint kept only in the same
  database protects against nothing. Submission is idempotent per sequence and a stale
  head is rejected, so re-checkpoint after every append you want covered. The checkpoint
  requirement and its single opt-out are defined in [TRUST.md](TRUST.md).
- **Key rotation**: rotate client secrets by adding the new secret to the client list,
  rolling the deployment, then removing the old value. JWTs are short-lived, so no
  denylist is needed; reducing `cairn.security.jwt.ttl` shortens the overlap window.
- **TLS**: terminate at a reverse proxy or ingress. Set
  `CAIRN_TRUST_FORWARDED_HEADERS=true` only behind a proxy you control, otherwise the
  rate limiter can be keyed on a spoofable header.
- **CSRF**: disabled because the API is stateless and bearer-only. Do not add cookie
  authentication without re-enabling it.
- **Swagger UI** is public by default. Disable springdoc in production if the API
  surface must not be discoverable.

## Configuration

All settings are passed through environment variables. The `prod` profile has no
defaults for credentials and refuses to start without them.

| Variable | Default (local or base profile) | Purpose |
|---|---|---|
| `CAIRN_DB_URL` | `jdbc:postgresql://localhost:5432/cairn` | JDBC URL |
| `CAIRN_DB_USER` | `cairn` | Database user |
| `CAIRN_DB_PASSWORD` | `cairn` | Database password, required in `prod` |
| `CAIRN_DB_POOL_SIZE` | `10` (`20` in `prod`) | Hikari maximum pool size |
| `CAIRN_PORT` | `8080` | HTTP port |
| `CAIRN_JWT_SECRET` | development value | HS256 signing key, 32 bytes or more, required in `prod` |
| `CAIRN_JWT_ISSUER` | `cairn` | `iss` value that is validated |
| `CAIRN_READER_ID` / `CAIRN_READER_SECRET` | `cairn-reader` / `reader-dev-secret` | Reader client |
| `CAIRN_ATTESTOR_ID` / `CAIRN_ATTESTOR_SECRET` | `cairn-attestor` / `attestor-dev-secret` | Attestor client |
| `CAIRN_ADMIN_ID` / `CAIRN_ADMIN_SECRET` | `cairn-admin` / `admin-dev-secret` | Admin client |
| `CAIRN_RATE_LIMIT_PER_MINUTE` | `120` | Requests per principal per minute |
| `CAIRN_RATE_LIMIT_BURST` | `120` | Token bucket burst |
| `CAIRN_TRUST_MODE` | `STRICT` | `STRICT` rejects unsigned and version 1 appends; `LEGACY` is the migration window |
| `CAIRN_REQUIRE_CHECKPOINT` | `true` | Checkpoint condition for `TRUSTED`; see [TRUST.md](TRUST.md) |
| `CAIRN_TRUST_FORWARDED_HEADERS` | `false` (`true` in compose) | Trust `X-Forwarded-*` behind a proxy |
| `CAIRN_CORS_ORIGINS` | empty | Comma-separated allowed origins |
| `CAIRN_TRACE_SAMPLE` | `0.1` | Trace sampling probability |
| `CAIRN_OTLP_ENABLED` | `false` (`true` in `prod`) | OTLP export |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | `http://localhost:4318/v1/traces` | OTLP collector endpoint |
| `CAIRN_LOG_FORMAT` | `ecs` | Console log format |
| `CAIRN_VERSION` / `CAIRN_GIT_COMMIT` | `0.1.2` / `unknown` | Values exposed by actuator `info` |

The JWT TTL is set in `application.yml` to `15m`. Flyway validation is enabled on
migrate, and `ddl-auto: validate` means Hibernate never creates the schema.

## Troubleshooting

| Symptom | Likely cause | Action |
|---|---|---|
| 401 from `/api/v1/auth/token` | Wrong `clientId` or `clientSecret`, or a development client under `prod` | Use a client configured in `cairn.security.clients` |
| 401 on every request after deploy | `CAIRN_JWT_SECRET` changed without issuing new tokens | Reissue tokens; they live 15 minutes |
| Service refuses to start in `prod` | Development or missing secrets | Set every variable in `.env.example`; `ProductionSafetyCheck` names the missing field |
| Flyway fails at startup | Database schema does not match the migrations | Do not change `ddl-auto`; align `V1__initial_schema.sql` and `V2__trusted_provenance.sql` or restore a matching backup |
| 422 with `signatureStatus` | Producer signs a different statement, uses a revoked or retired key, or omits a component | Fix the statement or key. `STRIPPED_HYBRID` means a missing component; `PAYLOAD_DIGEST_MISMATCH` means note, predicate, kind or builder does not match what was signed |
| 409 `duplicate-builder` or `duplicate-key` | Name or `keyId` already registered | Use the existing name or key id, or choose another |
| 428 Precondition Required | Append without `If-Match` | Send the current ETag from `GET` or from the create or verify response |
| 412 Precondition Failed | Stale ETag | Read the current ETag from the response header and retry |
| 409 `invalid-state` | Cairn is revoked | Revocation is terminal; create a new cairn |
| 409 `duplicate-cairn` | `(subject, subjectDigest)` already exists | Use the existing cairn or change the digest |
| 413 Payload Too Large | Canonical payload exceeds 64 KiB | Reduce or split the predicate |
| 429 Too Many Requests | Above 120 per minute per principal | Wait for `Retry-After`, raise the limit, or deploy more replicas |
| 404 for a cairn id | UUID does not exist or is malformed | Check the UUID |
| 400 with `errors[]` | Validation failure (subject is not a URI, digest is not `sha256:` plus 64 hex, note over 2,000 characters) | Fix the fields named in the response |
| Slow `GET /api/v1/cairns/{id}` | The whole chain is returned in one response | Use the paginated `/attestations` endpoint for large chains |
| Data lost in `local` | H2 is in memory | Use PostgreSQL for persistence |
| Integration tests skipped | Docker unavailable | Run PostgreSQL and set `CAIRN_IT_PG_*`, or use CI |
| `address already in use` | Port 8080 is occupied | Change `CAIRN_PORT` or pass `--server.port` |
| Swagger reachable publicly | Default behavior | Disable springdoc in production if needed |

## Deployment checklist

1. Database reachable, credentials supplied, Flyway `validate` succeeds on boot.
2. `prod` profile active; startup fails if secrets are defaults
   (`ProductionSafetyCheck`).
3. Readiness probe wired to `/actuator/health/readiness`, liveness to
   `/actuator/health/liveness` with a higher failure threshold than readiness.
4. Log shipping parses ECS JSON; `correlationId` is indexed.
5. OTLP endpoint configured if tracing is wanted; otherwise leave export disabled.
6. Trust mode chosen, builder keys registered for the producers that will sign, and a
   checkpoint key provisioned outside the registry.
7. Alert on `outcome="chain_broken"`, distrusted verification, readiness flapping, 5xx
   rate and pool saturation.
8. Backups verified by an actual restore, not just a successful dump.
