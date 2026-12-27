# Architecture

## Overview

`ktor-plugin-audit` is a Ktor plugin that provides structured audit logging for HTTP
requests. It intercepts the application pipeline, collects contextual data, applies
redaction to sensitive fields, and forwards an `AuditEvent` to a configurable `AuditSink`.
A file-based sink (`JsonLinesSink`) writes JSON lines with a hash chain for integrity.

## Components

- **AuditPlugin**: Ktor plugin installed on the `Application`. It wraps the call pipeline,
  initializes an `AuditContext` stored in call attributes, measures duration, gathers actor
  and outcome, and writes the event to the sink. It handles exceptions from the handler and
  sink failures according to `FailurePolicy`.

- **AuditContext**: Internal mutable holder for per-request data (action, resource, details).
  It is stored in the call attributes and modified by route extensions.

- **AuditEvent**: Immutable data class representing the final event. Fields include id,
  timestamp, actor, action, resource, outcome, status, duration, request ID, and redacted details.

- **AuditSink**: Interface for event consumers. Implementations include `JsonLinesSink`.

- **JsonLinesSink**: Appends each event as a JSON line with a `prevHash` field that references
  the SHA-256 hash of the previous line, forming a tamper-evident chain. `verifyChain` reads
  the file and checks the chain integrity.

- **Extensions**: `Route.audited` sets the action, `ApplicationCall.auditResource` and
  `auditDetail` add resource and detail data.

## Request Flow

1. Request enters the application pipeline.
2. `AuditPlugin` intercepts at the `Monitoring` phase, creates an `AuditContext`, and stores it.
3. The request proceeds to routing and handlers.
4. Handlers may call `auditResource`, `auditDetail`, or the route is defined with `audited`.
5. After the handler completes (or throws), the plugin collects the context, computes outcome
   based on status or exception, extracts/validates request ID, builds an `AuditEvent`,
   applies redaction to details, and writes it to the sink.
6. If the sink fails, the plugin applies `FailurePolicy`: DENY responds with 503 and clears
   any response headers; CONTINUE calls `onSinkError` and rethrows the original exception if any.

## Redaction

Sensitive keys are defined as a default set (`password`, `token`, `authorization`, `secret`)
plus any user-supplied keys in the plugin configuration. Redaction is case-insensitive and
recursive, covering nested maps and lists. Values associated with sensitive keys are replaced
with `[redacted]`.

## Request ID

The plugin reads the `X-Request-Id` header. If present and matching `[A-Za-z0-9_-]{1,64}`,
it is used as the request ID. Otherwise, a new UUID is generated. This prevents log injection
via malformed headers.

## Chain Integrity

`JsonLinesSink` computes the SHA-256 of each JSON line (including its `prevHash` field) and
uses that as the next line's `prevHash`. The first line uses a fixed genesis hash (`"0"`).
`verifyChain` recomputes hashes and compares `prevHash` values, returning the first line
number where a mismatch occurs (0 if intact).

## Concurrency

`JsonLinesSink` uses a `Mutex` to serialize writes, ensuring atomic append and hash chain
construction under concurrent calls.
