# Testing

## Running

```bash
./gradlew test
```

## Policy

Tests are JUnit 5 tests using Ktor's `testApplication`; they use no network and no external service. They assert the observable event fields, redaction, request ID handling, failure policies, JSON-lines chain writing and chain verification.

## Tiers

All tests are local JUnit 5 tests and run in the default Gradle test task. There is no separate conformance tier, property-based test suite or external tool setup in this repository.

## Layout

Tests live in `src/test/kotlin/io/github/trysac/ktor_plugin_audit/`:

- `AuditPluginTest.kt`: installs `AuditPlugin` with a recording or failing sink; covers event fields and outcomes, `audited`, resource/details, redaction, `X-Request-Id` validation, `FailurePolicy.DENY` probe 503, `FailurePolicy.DENY` with `JsonLinesSink`, and `FailurePolicy.CONTINUE` with `onSinkError`.
- `JsonLinesSinkTest.kt`: writes a chain, verifies that `verifyChain` detects a modified, removed or moved line, and checks hash-like detail keys.
- `ConcurrencyTest.kt`: 200 concurrent `JsonLinesSink.write` calls produce 200 lines and an intact chain.
- `RedactionTest.kt`: case-insensitive redaction of sensitive keys and recursive redaction in nested maps and lists.

There are no test resources or fixtures.
