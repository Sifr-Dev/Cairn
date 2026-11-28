# Security policy

## Reporting

Open a private security advisory on
[github.com/Sifr-Dev/Cairn/security/advisories](https://github.com/Sifr-Dev/Cairn/security/advisories/new)
or email the maintainer listed on the GitHub profile. Please do not open a public issue
for a vulnerability.

Include: affected version or commit, a reproduction, and the impact you believe it has.
Expect an acknowledgement within a few days; this is a single-maintainer project, not a
staffed product.

## Supported versions

| Version | Supported |
|---|---|
| 0.1.x | yes, best effort |

## Scope

In scope:

- authentication and authorization bypass in the HTTP API;
- chain integrity defects: a modification that verification reports as `VALID`;
- injection, deserialization or resource-exhaustion issues reachable through the API;
- secret leakage in logs, error responses or the repository;
- container or dependency configuration that weakens the defaults in this repository.

Out of scope by design (documented in `docs/THREAT-MODEL.md`):

- a full rewrite of a chain including the recorded head, by an actor with direct
  database write access;
- absence of cryptographic signature verification;
- the embedded HS256 issuer being used in production instead of an external IdP;
- rate limiting being per instance rather than global.
