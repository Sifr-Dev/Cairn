# Changelog

Notable changes to Cairn. The format follows Keep a Changelog and the project uses
semantic versioning. The version in `pom.xml` and the newest Git tag must agree with the
newest released entry here.

## Unreleased

### Changed

- Documentation restructured around architecture, trust, threat model, verification and
  operations. The checkpoint requirement is defined in one place.
- The Sifr v6 mark replaces the earlier brand asset.

## [0.1.1] - 2025-09-11

### Added

- Hybrid ML-DSA-65 (FIPS 204) and Ed25519 (RFC 8032) signature envelopes over
  domain-separated SHA-512 statements.
- Builder identities and hybrid key registration with a proof of possession.
- Key rotation and revocation, with historical signatures still verifiable.
- Externally signed checkpoints and the `cairn.trust.require-checkpoint-for-trusted`
  setting.
- Strict and legacy trust modes.
- NIST ACVP ML-DSA-65 signature vectors in the test suite.
- A PostgreSQL integration test that exercises signed chains.

### Changed

- The `VERIFIED` cairn status is now `CHAIN_INTACT`. `TRUSTED` requires verified hybrid
  signatures and a matching checkpoint.

## [0.1.0] - 2025-09-11

### Added

- Immutable cairn headers and append-only SHA-256 attestation chains.
- JWT bearer authentication with `READER`, `ATTESTOR` and `ADMIN` roles.
- Conditional writes with ETags and `If-Match`, and conditional reads with
  `If-None-Match`.
- RFC 7807 problem responses with correlation ids.
- Queries, pagination and terminal revocation.
- Flyway schema for PostgreSQL and H2 in PostgreSQL mode.
- Docker image, compose file, CI workflow and the OpenAPI contract.
- English and Arabic documentation.
