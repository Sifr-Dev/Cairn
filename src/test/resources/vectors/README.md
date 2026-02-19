# Signature test vectors

- `mldsa65-sigver-positive.json` and `mldsa65-sigver-negative.json` are individual
  ML-DSA-65 `sigVer` test cases extracted from the NIST ACVP-Server repository
  (`usnistgov/ACVP-Server`, `gen-val/json-files/ML-DSA-sigVer-FIPS204`,
  `internalProjection.json`, tcId 43 and tcId 31). The positive case has
  `testPassed: true`; the negative case is a modified signature that must not
  verify. They are used only by tests and are not part of the application runtime.
- Both cases are `parameterSet` ML-DSA-65, `signatureInterface` external,
  `preHash` pure, and both carry a non-empty FIPS 204 `context` string (149 and 13
  bytes). FIPS 204 signs the representative `0x00 || len(ctx) || ctx || M`, so the
  `context` field is required to reproduce the case; a verifier that assumes an
  empty context rejects the positive vector. Cairn's own statements are signed
  with the empty context and the registry never accepts a client-supplied one.
- The Ed25519 vector is RFC 8032 section 7.1 test 1 and is embedded in
  `HybridSignatureVectorsTest` because it is only a few dozen bytes.
