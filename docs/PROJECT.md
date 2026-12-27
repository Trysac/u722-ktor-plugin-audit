# Project record

## Objective

Emit a structured audit event for each Ktor call with actor, action, resource and result, and hide sensitive fields.

## Scope

In scope: the public API documented in [README.md](../README.md) and covered by tests: `AuditPlugin`, `AuditEvent`, `Outcome`, `AuditSink`, `JsonLinesSink`, `FailurePolicy`, `Route.audited`, `ApplicationCall.auditResource`, `ApplicationCall.auditDetail` and `JsonLinesSink.verifyChain`.

Out of scope: storing request bodies, a search screen, and signatures with keys. The JSON-lines hash chain is tamper-evident only when the last hash is kept elsewhere.

## Timeline

| Date | Event                                                 |
| ---- | ----------------------------------------------------- |
| 2026 | Repository created from the factory utility template. |

## Effort metrics

Measured values only; a value that has not been measured stays "pending measurement".

| Metric                  | Value               |
| ----------------------- | ------------------- |
| Tokens (input / output) | 3010236 / 154649    |
| Hours (human)           | pending measurement |
| Cost (USD)              | 0.2116              |
