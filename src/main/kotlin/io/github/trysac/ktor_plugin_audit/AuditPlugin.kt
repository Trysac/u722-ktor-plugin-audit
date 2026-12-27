package io.github.trysac.ktor_plugin_audit

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.BaseApplicationPlugin
import io.ktor.server.request.header
import io.ktor.server.response.respond
import io.ktor.util.AttributeKey
import java.time.Instant
import java.util.UUID

/**
 * Ktor plugin that emits a structured [AuditEvent] for every request passing through the pipeline.
 *
 * Install with configuration:
 * ```
 * install(AuditPlugin) {
 *     sink = mySink
 *     actor { call -> call.principal<MyPrincipal>()?.name ?: "anonymous" }
 * }
 * ```
 */
public class AuditPlugin internal constructor() {
    /**
     * Configuration for [AuditPlugin].
     */
    public class Configuration {
        /**
         * Sink that receives audit events. Must be set before installation.
         */
        public lateinit var sink: AuditSink

        private var actorExtractor: suspend (ApplicationCall) -> String = { DEFAULT_ACTOR }

        /**
         * Sets the function that extracts the actor identifier from the call.
         * Defaults to a function returning "anonymous".
         *
         * @param block the actor extraction function
         */
        public fun actor(block: suspend (ApplicationCall) -> String) {
            actorExtractor = block
        }

        /**
         * Resolves the actor identifier for [call], falling back to "anonymous".
         *
         * @param call the application call
         * @return the actor identifier
         */
        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        internal suspend fun resolveActor(call: ApplicationCall): String =
            try {
                actorExtractor(call)
            } catch (t: Throwable) {
                DEFAULT_ACTOR
            }

        /**
         * Policy applied when the sink fails. Defaults to [FailurePolicy.CONTINUE].
         */
        public var failurePolicy: FailurePolicy = FailurePolicy.CONTINUE

        /**
         * Additional keys to redact in details, case-insensitive. Defaults to empty set.
         */
        public var redact: Set<String> = emptySet()

        /**
         * Callback invoked when the sink fails and failurePolicy is CONTINUE. Defaults to no-op.
         */
        public var onSinkError: suspend (ApplicationCall, Throwable) -> Unit = { _, _ -> }

        /** Returns whether [sink] has been initialized. */
        internal fun sinkInitialized(): Boolean = this::sink.isInitialized
    }

    /**
     * Companion object acting as the Ktor plugin key.
     */
    public companion object Plugin : BaseApplicationPlugin<Application, Configuration, AuditPlugin> {
        /** Attribute key for the plugin instance. */
        override val key: AttributeKey<AuditPlugin> = AttributeKey("AuditPlugin")

        /**
         * Installs the plugin into the application pipeline.
         */
        override fun install(
            pipeline: Application,
            configure: Configuration.() -> Unit,
        ): AuditPlugin {
            val configuration = Configuration().apply(configure)
            check(configuration.sinkInitialized()) { "AuditPlugin: sink must be set" }
            val sink = configuration.sink
            pipeline.intercept(ApplicationCallPipeline.Monitoring) {
                processAudit(context, configuration, sink) { proceed() }
            }
            return AuditPlugin()
        }
    }
}

/** Default actor when none is configured or extraction fails. */
private const val DEFAULT_ACTOR: String = "anonymous"

/** Action used when no action was set through [Route.audited]. */
private const val UNKNOWN_ACTION: String = "unknown"

/** Nanoseconds in one millisecond. */
private const val NANOS_PER_MILLISECOND: Long = 1_000_000L

/** Largest 3xx status code. */
private const val REDIRECT_MAX_STATUS: Int = 399

/** Default sensitive keys. */
private val DEFAULT_SENSITIVE_KEYS: Set<String> = setOf("password", "token", "authorization", "secret")

/** Request ID validation regex: 1-64 characters of letters, digits, underscores, or hyphens. */
private val REQUEST_ID_REGEX: Regex = Regex("[A-Za-z0-9_-]{1,64}")

@Suppress("TooGenericExceptionCaught", "SwallowedException")
private suspend fun processAudit(
    call: ApplicationCall,
    configuration: AuditPlugin.Configuration,
    sink: AuditSink,
    proceedCall: suspend () -> Unit,
) {
    val auditContext = AuditContext()
    call.attributes.put(AuditContextKey, auditContext)
    val event = newEvent(call)

    if (configuration.failurePolicy == FailurePolicy.DENY) {
        try {
            sink.probe()
        } catch (sinkError: Throwable) {
            call.respond(HttpStatusCode.ServiceUnavailable)
            return
        }
        val failure = proceedCatching(proceedCall)
        completeEvent(event, call, auditContext, configuration, failure)
        try {
            sink.write(event)
        } catch (sinkError: Throwable) {
            configuration.onSinkError(call, sinkError)
        }
        failure?.let { throw it }
        return
    }

    val failure = proceedCatching(proceedCall)
    completeEvent(event, call, auditContext, configuration, failure)
    try {
        sink.write(event)
    } catch (sinkError: Throwable) {
        configuration.onSinkError(call, sinkError)
    }
    failure?.let { throw it }
}

@Suppress("TooGenericExceptionCaught")
private suspend fun proceedCatching(proceedCall: suspend () -> Unit): Throwable? =
    try {
        proceedCall()
        null
    } catch (t: Throwable) {
        t
    }

private fun newEvent(call: ApplicationCall): AuditEvent =
    AuditEvent(
        id = UUID.randomUUID().toString(),
        at = Instant.now(),
        actor = DEFAULT_ACTOR,
        action = UNKNOWN_ACTION,
        resource = null,
        outcome = Outcome.FAILURE,
        status = null,
        durationMs = 0L,
        requestId = getOrCreateRequestId(call),
        details = emptyMap(),
    )

/** Creates a placeholder event used by [AuditSink.probe] to test sink availability. */
internal fun probeEvent(): AuditEvent =
    AuditEvent(
        id = UUID.randomUUID().toString(),
        at = Instant.now(),
        actor = DEFAULT_ACTOR,
        action = UNKNOWN_ACTION,
        resource = null,
        outcome = Outcome.FAILURE,
        status = null,
        durationMs = 0L,
        requestId = UUID.randomUUID().toString(),
        details = emptyMap(),
    )

@Suppress("TooGenericExceptionCaught", "SwallowedException")
private suspend fun completeEvent(
    event: AuditEvent,
    call: ApplicationCall,
    auditContext: AuditContext,
    configuration: AuditPlugin.Configuration,
    throwable: Throwable?,
) {
    val serverError = HttpStatusCode.InternalServerError.value
    val statusCode = call.response.status()?.value ?: if (throwable != null) serverError else null
    val sensitiveKeys = configuration.redact.map { it.lowercase() }.toSet() + DEFAULT_SENSITIVE_KEYS
    event.actor = configuration.resolveActor(call)
    event.action = auditContext.action ?: UNKNOWN_ACTION
    event.resource = auditContext.resource
    event.outcome = outcomeOf(statusCode, throwable)
    event.status = statusCode
    event.durationMs = (System.nanoTime() - auditContext.startTimeNanos) / NANOS_PER_MILLISECOND
    event.details = redactMap(auditContext.details, sensitiveKeys)
}

private fun outcomeOf(
    statusCode: Int?,
    throwable: Throwable?,
): Outcome =
    when {
        throwable != null || statusCode == null -> {
            Outcome.FAILURE
        }

        statusCode in HttpStatusCode.OK.value..REDIRECT_MAX_STATUS -> {
            Outcome.SUCCESS
        }

        statusCode == HttpStatusCode.Unauthorized.value || statusCode == HttpStatusCode.Forbidden.value -> {
            Outcome.DENIED
        }

        else -> {
            Outcome.FAILURE
        }
    }

/**
 * Retrieves the request ID from the X-Request-Id header if it matches the allowed pattern,
 * otherwise generates a new UUID.
 */
private fun getOrCreateRequestId(call: ApplicationCall): String {
    val header = call.request.header("X-Request-Id")
    if (header != null && REQUEST_ID_REGEX.matches(header)) {
        return header
    }
    return UUID.randomUUID().toString()
}
