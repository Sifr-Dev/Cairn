# Operations

**Languages:** English | [العربية](ar/OPERATIONS.md)

This document is written for whoever is on call for a Cairn deployment. It is
deliberately specific about what is implemented and what is only a recommendation.

## Service level objectives

These are **targets**, not measured results. No load test has been run against this
service (see the README limitations).

| SLI | Objective | Measurement |
|---|---|---|
| Availability of reads (`GET /api/v1/cairns*`) | 99.9% of requests non-5xx over 30 days | `http_server_requests_seconds_count{status=~"5.."}` / total |
| Availability of appends | 99.5% non-5xx, excluding client 4xx | same, filtered to `POST /api/v1/cairns/**` |
| Read latency | p99 < 150 ms at 50 req/s per instance | `http_server_requests_seconds` histogram |
| Append latency | p99 < 300 ms at 20 req/s per instance | same, POST routes |
| Verification latency | p99 < 1 s for chains up to 10,000 entries | `cairn_chain_verify_duration_seconds` |
| Integrity alarm | zero tolerated `outcome="invalid"` events without a matching operator action | `cairn_chain_verifications_total{outcome="invalid"}` |

Error budget policy: if the 30-day append budget is exhausted, freeze non-urgent
schema changes and prioritise the failure mode that consumed it.

## Signals

- **Metrics** (`/actuator/prometheus`, ADMIN only):
  - `http_server_requests_seconds` — latency and status by route.
  - `cairn_chain_verifications_total{outcome}` — `valid`, `invalid`, `empty`.
  - `cairn_chain_verify_duration_seconds{outcome}` — verification cost.
  - `cairn_attestations_appended_total`, `cairn_cairns_total` — write volume
    (Micrometer drops the `created` suffix in Prometheus exposition).
  - `hikaricp_connections_*` — pool saturation; `jvm_*` — heap and GC.
- **Logs**: ECS JSON on stdout (`CAIRN_LOG_FORMAT=ecs`). Every request log and every
  problem response carries `correlationId` from `X-Request-Id` (validated to
  `[A-Za-z0-9._-]{8,64}`, otherwise regenerated). Join logs to traces by trace id.
- **Traces**: OpenTelemetry via `spring-boot-starter-opentelemetry`. Export is off by
  default; set `CAIRN_OTLP_ENABLED=true` and `OTEL_EXPORTER_OTLP_ENDPOINT`. Sampling
  defaults to 10% (`CAIRN_TRACE_SAMPLE`).
- **Health**: `/actuator/health/liveness` and `/actuator/health/readiness`. Readiness
  includes the database. `show-details` is `never` in the `prod` profile.

## Failure modes

| Failure | Symptom | Detection | Response |
|---|---|---|---|
| Database unreachable | readiness DOWN, appends 500, reads 500 | readiness probe, `hikaricp_connections_acquire_seconds` | fail over the primary; the service holds no local state to reconcile |
| Connection pool exhausted | p99 climb, `connection-timeout` errors | `hikaricp_connections_pending` > 0 | raise `CAIRN_DB_POOL_SIZE` only after checking query latency; otherwise scale replicas |
| Verification reports `INVALID` | `outcome="invalid"` counter and 200 response with failures | alert on any invalid outcome | treat as an integrity incident: stop appends to that cairn (status becomes `FAILED` automatically), snapshot the row and its audit trail, do not "repair" hashes |
| Concurrent append conflict | 412 on `If-Match`, or 409 on optimistic lock race | client error rate on POST attestations | expected under contention; clients re-read the ETag and retry. A sustained spike means a producer is not honouring ETags |
| Revoked cairn receiving appends | 409 `invalid-state` | client error rate | expected; producers must stop after revocation |
| Rate limiter saturation | 429 with `Retry-After` | `429` rate by principal | per-instance by design; scale out or move limiting to the gateway |
| JWT secret rotation | all requests 401 after deploy | 401 spike right after rollout | rotate issuer and verifiers together; tokens live 15 minutes |
| Disk full on PostgreSQL | writes fail, reads may succeed | database alerts | free space; WAL growth is the usual cause |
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
# then, for a full per-link report:
curl -s -X POST -H "Authorization: Bearer $TOKEN" http://HOST:8080/api/v1/cairns/$ID/verify | jq
```

Before any manual database intervention, snapshot the affected rows:

```sql
SELECT * FROM cairn WHERE id = :id;
SELECT * FROM attestation WHERE cairn_id = :id ORDER BY seq_no;
```

Never update `payload_json`, `entry_hash` or `head_hash` to make verification pass.
A failed verification is the product working; rewriting it destroys the evidence.

Backups: use `pg_dump`/physical backups of the whole database. Restoring a partial
table breaks the foreign-key and unique constraints; restore the database as a unit.
Flyway migrations are forward-only; there are no down migrations, so a rollback is a
restore, not a schema downgrade.

## Capacity

- Reads are single-row lookups plus one ordered scan of `attestation` by
  `(cairn_id, seq_no)`; the indexes in `V1__initial_schema.sql` cover these paths.
- `GET /cairns/{id}` returns the entire chain. A cairn with thousands of attestations
  produces a large response; use the paginated `/attestations` endpoint for large
  chains and treat this as a known API limitation.
- Verification is `O(n)` SHA-256 work in the request thread, capped by payload size
  (64 KiB per predicate) rather than by count.
- The service is stateless apart from the in-memory rate limiter, so horizontal
  scaling is safe for correctness. Remember that rate limits multiply per replica.

## Security operations

- **Secrets**: `CAIRN_JWT_SECRET` (32+ bytes), client secrets, database password. The
  `prod` profile fails fast if the published development values are still in use.
- **Key rotation**: rotate client secrets by adding the new secret to the client list,
  rolling the deployment, then removing the old value. JWTs are short-lived, so no
  denylist is needed; reducing `cairn.security.jwt.ttl` shortens the overlap window.
- **TLS**: terminate at a reverse proxy or ingress. Set
  `CAIRN_TRUST_FORWARDED_HEADERS=true` only behind a proxy you control, otherwise the
  rate limiter can be keyed on a spoofable header.
- **CSRF**: disabled because the API is stateless and bearer-only; do not add cookie
  authentication without re-enabling it.
- **Swagger UI** is public by default. Disable springdoc in production if the API
  surface should not be discoverable.

## Deployment checklist

1. Database reachable, credentials supplied, Flyway `validate` succeeds on boot.
2. `prod` profile active; startup fails if secrets are defaults (`ProductionSafetyCheck`).
3. Readiness probe wired to `/actuator/health/readiness`, liveness to
   `/actuator/health/liveness` with a higher failure threshold than readiness.
4. Log shipping parses ECS JSON; `correlationId` is indexed.
5. OTLP endpoint configured if tracing is wanted; otherwise leave export disabled.
6. Alert on `outcome="invalid"`, readiness flapping, 5xx rate and pool saturation.
7. Backups verified by an actual restore, not just a successful dump.
