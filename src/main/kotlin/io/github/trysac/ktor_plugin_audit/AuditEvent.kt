package io.github.trysac.ktor_plugin_audit

import java.time.Instant

/**
 * Structured audit event produced for every audited call.
 *
 * The mutable properties are filled in once the call has completed; a sink that receives the
 * event before the handler runs (see [FailurePolicy.DENY]) observes the completed values.
 *
 * @property id unique event identifier
 * @property at timestamp of the event
 * @property actor identifier of the actor responsible, extracted by the configured actor function
 * @property action logical action name, e.g. "order.cancel"
 * @property resource optional resource identifier, e.g. "order:123"
 * @property outcome classification of the call result
 * @property status HTTP status code if available, null if no response was set
 * @property durationMs elapsed time in milliseconds
 * @property requestId correlation ID from the X-Request-Id header or a generated UUID
 * @property details additional data collected during the call, with sensitive values redacted
 */
public data class AuditEvent(
    val id: String,
    val at: Instant,
    var actor: String,
    var action: String,
    var resource: String?,
    var outcome: Outcome,
    var status: Int?,
    var durationMs: Long,
    val requestId: String,
    var details: Map<String, Any?>,
)

/**
 * Outcome of an audited call based on the HTTP status code or exception.
 */
public enum class Outcome {
    /** 2xx or 3xx status */
    SUCCESS,

    /** 401 or 403 status */
    DENIED,

    /** any other status or an exception */
    FAILURE,
}
