# ktor-plugin-audit

A Ktor plugin that emits one structured `AuditEvent` per `ApplicationCall`. It records actor, action, resource, outcome, status, duration and request ID, redacts sensitive detail values, and can write tamper-evident JSON lines through `JsonLinesSink`.

Security limits are described in [docs/SECURITY.md](docs/SECURITY.md).

## Installation

This library is not yet published. Install from the repository:

```bash
git clone https://github.com/Trysac/u722-ktor-plugin-audit.git
cd u722-ktor-plugin-audit
./gradlew publishToMavenLocal
```

Then add the dependency to your build:

```kotlin
implementation("io.github.trysac:ktor-plugin-audit:0.1.0")
```

## Usage

```kotlin
import io.github.trysac.ktor_plugin_audit.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.nio.file.Paths

fun Application.auditRoutes() {
    install(AuditPlugin) { sink = JsonLinesSink(Paths.get("audit.log")); actor { "user" } }
    routing { get("/hello") { call.auditResource("greeting", "42"); call.respondText("Hello") } }
}
```

### Redaction

`AuditEvent.details` is redacted recursively. Keys containing `password`, `token`, `authorization` or `secret` (case-insensitive), plus any key added to `redact`, are replaced with `[redacted]`; nested maps and lists are traversed.

### Failure Policies

`FailurePolicy.CONTINUE` (default) calls `onSinkError` when `AuditSink.write` throws and then continues with the original response or rethrows the handler exception. `FailurePolicy.DENY` calls `AuditSink.probe()` before the handler; if the probe throws, the plugin responds `503 Service Unavailable` and the handler does not run. A write failure after the handler is also passed to `onSinkError`.

### Chain Verification

```kotlin
val firstBadLine = JsonLinesSink.verifyChain(Paths.get("audit.log"))
if (firstBadLine != 0) {
    println("Audit log changed at line $firstBadLine")
}
```

`JsonLinesSink` writes one JSON object per line with `prevHash` and `hash`. `verifyChain` returns `0` for an intact chain or the 1-based number of the first line whose `prevHash` or `hash` does not match. The chain has no secret key, so it shows changes only if the last hash is kept elsewhere.

## Public API

- `AuditPlugin`: install with `install(AuditPlugin) { sink = ... }`. `sink` is required; installation fails with `IllegalStateException` if it is unset. `actor { call -> ... }` defaults to `"anonymous"`; an exception in the actor function also yields `"anonymous"`. `failurePolicy` is `CONTINUE` by default, `redact` adds sensitive keys, and `onSinkError` handles sink write errors.
- `AuditEvent`: mutable data class with `id`, `at`, `actor`, `action`, `resource`, `outcome`, `status`, `durationMs`, `requestId` and `details`. Mutable fields are filled after the call completes.
- `Outcome`: `SUCCESS` for 2xx and 3xx status, `DENIED` for 401 and 403, `FAILURE` for other statuses, a missing status or an exception.
- `AuditSink`: `suspend fun write(event: AuditEvent)`; `suspend fun probe()` defaults to writing a placeholder event and can be overridden.
- `JsonLinesSink(path)`: file-backed sink with a per-instance `Mutex`; `probe()` opens the file for append without writing a line.
- Extensions: `Route.audited(action) { ... }`, `ApplicationCall.auditResource(type, id)` and `ApplicationCall.auditDetail(key, value)`. They throw `IllegalStateException` if the plugin is not installed.
- `X-Request-Id` is used when it matches `[A-Za-z0-9_-]{1,64}`; otherwise a UUID is generated. A handler exception with no response status is recorded as status `500`; the exception is rethrown after the event is written.
- Limits: request bodies are not stored; there is no search screen and no key-based signature for the hash chain.

## How to verify

```bash
./gradlew test
./gradlew koverHtmlReport
```

The coverage report is written to `build/reports/kover/html/index.html`.

## License

MIT
