#!/usr/bin/env bash
# Regenerates openapi.json from the running application's spec.
#
# The contract test writes target/openapi.json on every run (and fails if the
# committed copy differs). This script runs that test with failures ignored and
# copies the fresh document, so a deliberate route change is a two-step commit:
# edit the controller, run this script, commit both files.
set -euo pipefail
cd "$(dirname "$0")/.."

mvn -B -q -Dtest=OpenApiContractTest -Dmaven.test.failure.ignore=true test
cp target/openapi.json openapi.json
echo "openapi.json refreshed from target/openapi.json"
