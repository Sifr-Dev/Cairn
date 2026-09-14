# Changelog

Notable changes to Cairn. The format follows Keep a Changelog and the project uses
semantic versioning. The version in `pom.xml` and the newest Git tag must agree with the
newest released entry here.

## Unreleased

_Nothing yet._

## [0.1.2] - 2025-11-13

### Added

- Arabic editions of the architecture, trust, threat model, verification and operations
  documents, alongside a rebuilt Arabic README.
- A `release` Maven profile that attaches sources and Javadoc, signs the artifacts and
  targets the Central Portal, with publishing left manual.
- A tag-driven release workflow that checks the tag against the project version and
  publishes the runnable jar with `SHA256SUMS`.
- Distribution packaging for Debian, Fedora, openSUSE, Gentoo and Nix.

### Changed

- The trust layer is the single reference for the checkpoint requirement; every other
  document defers to it, so the rule is stated once.
- Documentation restructured around architecture, trust, threat model, verification and
  operations.
- The Sifr v6 mark replaces the earlier brand asset.

### Fixed

- The genesis hash is documented as committing to the subject, digest and media type
  only, which matches the implementation.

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
