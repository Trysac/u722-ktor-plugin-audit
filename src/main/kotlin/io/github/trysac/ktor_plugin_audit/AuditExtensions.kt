package io.github.trysac.ktor_plugin_audit

import io.ktor.server.application.ApplicationCall
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext

/**
 * Registers a handler on this [Route] that sets the audit action before executing the body.
 *
 * @param action the action name to record
 * @param body the request handler
 * @return this route for chaining
 */
public fun Route.audited(
    action: String,
    body: suspend RoutingContext.() -> Unit,
): Route {
    handle {
        val auditCtx =
            call.attributes.getOrNull(AuditContextKey)
                ?: error("AuditPlugin is not installed")
        auditCtx.action = action
        body()
    }
    return this
}

/**
 * Sets the resource identifier for the current audit event.
 *
 * @param type the resource type, e.g. "order"
 * @param id the resource identifier, e.g. "123"
 */
public fun ApplicationCall.auditResource(
    type: String,
    id: String,
) {
    val auditCtx =
        attributes.getOrNull(AuditContextKey)
            ?: error("AuditPlugin is not installed")
    auditCtx.resource = if (type.isNotEmpty() && id.isNotEmpty()) "$type:$id" else type.ifEmpty { id }
}

/**
 * Adds a key-value pair to the audit event's details. Sensitive keys are redacted later.
 *
 * @param key the detail key
 * @param value the detail value
 */
public fun ApplicationCall.auditDetail(
    key: String,
    value: Any?,
) {
    val auditCtx =
        attributes.getOrNull(AuditContextKey)
            ?: error("AuditPlugin is not installed")
    auditCtx.details[key] = value
}
