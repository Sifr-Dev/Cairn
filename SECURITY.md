# Security policy

## Reporting

Open a private security advisory on
[github.com/Sifr-Dev/Cairn/security/advisories](https://github.com/Sifr-Dev/Cairn/security/advisories/new)
or email the maintainer listed on the GitHub profile. Do not open a public issue for a
vulnerability.

Include the affected version or commit, a reproduction, and the impact you believe it
has. Expect an acknowledgement within a few days. This is a single-maintainer project,
not a staffed product.

## Supported versions

| Version | Supported |
|---|---|
| 0.1.x | yes, best effort |

## Scope

In scope:

- authentication and authorization bypass in the HTTP API;
- chain integrity defects: a modification that verification reports as valid;
- signature verification defects: a hybrid envelope that is accepted without both
  components verifying, or a statement that is accepted under the wrong domain;
- checkpoint defects: a head that is accepted while the latest checkpoint does not match
  it, or a checkpoint signature that is accepted for the wrong key or purpose;
- injection, deserialization or resource-exhaustion issues reachable through the API;
- secret leakage in logs, error responses or the repository;
- container or dependency configuration that weakens the defaults in this repository.

Out of scope by design, as documented in [docs/THREAT-MODEL.md](docs/THREAT-MODEL.md):

- a full rewrite of a chain including the recorded head, by an actor with direct
  database write access, when no checkpoint is kept outside the database;
- a deployment that disables the checkpoint requirement (see
  [docs/TRUST.md](docs/TRUST.md));
- the embedded HS256 issuer being used in production instead of an external identity
  provider;
- rate limiting being per instance rather than global;
- compromise of a builder's private key or of a checkpoint key held outside Cairn;
- post-quantum confidentiality. Cairn verifies ML-DSA-65 signatures; it does not provide
  a post-quantum transport.
