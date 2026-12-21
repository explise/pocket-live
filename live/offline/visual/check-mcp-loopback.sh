#!/usr/bin/env bash
# Opt-in loopback TLS replay. No external host, real key or credentials.
set -euo pipefail
cd "$(dirname "$0")/../.."
D="$(mktemp -d)"
trap 'rm -rf -- "$D"' EXIT
keytool -genkeypair -alias local -storepass test-local -keystore "$D/local.p12" \
    -storetype PKCS12 -keyalg EC -dname CN=localhost -ext SAN=ip:127.0.0.1 -validity 1
javac -cp build/tests -d "$D" offline/visual/tools/McpLocalReplay.java
java -ea -Djavax.net.ssl.keyStore="$D/local.p12" -Djavax.net.ssl.keyStorePassword=test-local \
    -Djavax.net.ssl.trustStore="$D/local.p12" -Djavax.net.ssl.trustStorePassword=test-local \
    -cp "$D:build/tests" com.pocketharness.live.McpLocalReplay
