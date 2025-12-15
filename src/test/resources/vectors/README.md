# Signature test vectors

- `mldsa65-sigver-positive.json` and `mldsa65-sigver-negative.json` are individual
  ML-DSA-65 `sigVer` test cases extracted from the NIST ACVP-Server repository
  (`usnistgov/ACVP-Server`, `gen-val/json-files/ML-DSA-sigVer-FIPS204`). The
  positive case has `testPassed: true`; the negative case is a modified signature
  that must not verify. They are used only by tests and are not part of the
  application runtime.
- The Ed25519 vector is RFC 8032 section 7.1 test 1 and is embedded in
  `HybridSignatureVectorsTest` because it is only a few dozen bytes.
