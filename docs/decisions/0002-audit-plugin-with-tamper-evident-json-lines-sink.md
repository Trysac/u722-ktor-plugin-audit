# Audit Plugin with Tamper-Evident JSON Lines Sink

Status: accepted (generated, pending human review)

## Context

The spec requires a Ktor plugin for structured audit logging with sensitive data redaction, request ID validation, failure policies, and a JSON-lines sink with hash chain verification. No existing solution in the template matches these requirements.

## Decision

Implement an `AuditPlugin` that intercepts the application pipeline, collects per-request data via call attributes, and writes an `AuditEvent` to a pluggable `AuditSink`. Provide `JsonLinesSink` that writes JSON lines with a SHA-256 hash chain. Enforce redaction of sensitive keys and validate request IDs. Support configurable failure policies (`DENY` and `CONTINUE`).

## Consequences

The library is self-contained, using only Ktor and Kotlin standard libraries. The plugin adds per-request overhead, but it is minimal. The hash chain ensures integrity of the audit log, though verification requires the file to be read entirely. Concurrency is handled via a mutex in the sink, guaranteeing a valid chain under parallel writes.
