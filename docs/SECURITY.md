# Security notes

## Threat model

This library writes audit events and, with `JsonLinesSink`, writes files. It does not authenticate the actor or authorize the action; those remain the application's responsibility.

Defended:

- Sensitive values in `AuditEvent.details` are redacted before the event is written. Matching is case-insensitive and substring-based for the default keys `password`, `token`, `authorization` and `secret`, plus keys configured in `redact`; nested maps and lists are traversed.
- `X-Request-Id` is accepted only when it matches `[A-Za-z0-9_-]{1,64}`; any other value is replaced by a generated UUID, so a header containing a line break does not reach the log.
- `FailurePolicy.DENY` probes the sink before the handler. If the probe throws, the call receives `503 Service Unavailable` and the handler is not run.
- `JsonLinesSink` serializes writes with a per-instance `Mutex`, and each line carries a `prevHash` and a SHA-256 self-hash. `verifyChain` reports the first line whose chain fields do not match.
- Request bodies are not recorded by the plugin, and detail values for sensitive keys are replaced with `[redacted]`.

Not defended:

- The actor is whatever the configured `actor` function returns; the plugin does not verify identity, roles or permissions.
- The hash chain is not signed and uses no secret key. An attacker who can rewrite the file can recompute the whole chain; changes are detectable only if the last hash is kept elsewhere.
- The file is not encrypted, and access control on the file path is left to the operating system and the application.
- `JsonLinesSink` uses one mutex per sink instance. Separate sink instances writing the same path are not coordinated.
- Sink failure handling depends on configuration: `CONTINUE` only calls `onSinkError` and the original response or exception continues; `DENY` only returns `503` when the pre-handler `probe()` fails.
- The `redact` list is substring-based; a detail key that contains a sensitive word is redacted, and an empty string entry is ignored by the redaction check.

## Publishing

No release has been uploaded to a registry. Publishing to Maven Central would need a namespace account and a signing key, neither of which is stored in the repository.
