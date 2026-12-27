package io.github.trysac.ktor_plugin_audit

import io.ktor.util.AttributeKey

/**
 * Mutable context stored in the call attributes while the request is being processed.
 *
 * @property startTimeNanos monotonic start time for duration calculation
 * @property action action name set via [Route.audited]
 * @property resource resource identifier set via [ApplicationCall.auditResource]
 * @property details additional data set via [ApplicationCall.auditDetail]
 */
internal data class AuditContext(
    val startTimeNanos: Long = System.nanoTime(),
    var action: String? = null,
    var resource: String? = null,
    val details: MutableMap<String, Any?> = mutableMapOf(),
)

/** Attribute key used to store the audit context in the call. */
internal val AuditContextKey: AttributeKey<AuditContext> = AttributeKey("AuditContext")
