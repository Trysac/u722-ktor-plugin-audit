package io.github.trysac.ktor_plugin_audit

/**
 * Sink that receives audit events.
 */
public interface AuditSink {
    /**
     * Persist or forward the given [event].
     *
     * @param event the audit event to write
     * @throws Exception if writing fails; the plugin handles this according to [FailurePolicy]
     */
    public suspend fun write(event: AuditEvent)

    /**
     * Checks that the sink can accept events before a request handler runs.
     *
     * The default implementation writes a placeholder event, so sinks that fail on [write]
     * are detected. Sinks that can verify availability without recording an event (for example
     * a file sink checking writability) should override this method.
     *
     * @throws Exception if the sink is not available
     */
    public suspend fun probe() {
        write(probeEvent())
    }
}
