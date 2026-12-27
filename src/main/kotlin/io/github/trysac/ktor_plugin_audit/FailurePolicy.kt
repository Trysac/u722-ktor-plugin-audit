package io.github.trysac.ktor_plugin_audit

/**
 * Policy applied when an [AuditSink] fails to write an event.
 */
public enum class FailurePolicy {
    /** Respond with 503 Service Unavailable and suppress the original response or exception. */
    DENY,

    /** Invoke the configured onSinkError callback and continue with the original response or exception. */
    CONTINUE,
}
