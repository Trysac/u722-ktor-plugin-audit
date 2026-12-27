package io.github.trysac.ktor_plugin_audit

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

private class BoomException : RuntimeException("boom")

private class SinkFailureException : RuntimeException("sink failed")

class AuditPluginTest {
    @TempDir
    lateinit var tempDir: Path

    private class RecordingSink : AuditSink {
        val events = mutableListOf<AuditEvent>()

        override suspend fun write(event: AuditEvent) {
            events.add(event)
        }
    }

    @Test
    fun emitsEventPerCallWithCorrectFields() =
        testApplication {
            val recorded = RecordingSink()
            application {
                // install(AuditPlugin) { sink = ...; actor { call -> ... } }
                install(AuditPlugin) {
                    sink = recorded
                    actor { "test-user" }
                }
                routing {
                    get("/ok") {
                        call.auditResource("order", "42")
                        call.auditDetail("reason", "cancellation")
                        call.respondText("OK")
                    }
                    get("/denied") {
                        call.respond(HttpStatusCode.Unauthorized)
                    }
                    get("/fail") {
                        throw BoomException()
                    }
                }
            }

            client.get("/ok")
            client.get("/denied")
            client.get("/fail")

            assertEquals(3, recorded.events.size)

            val okEvent = recorded.events[0]
            assertEquals("test-user", okEvent.actor)
            assertEquals("unknown", okEvent.action) // default if no audited
            assertEquals("order:42", okEvent.resource)
            assertEquals(Outcome.SUCCESS, okEvent.outcome)
            assertEquals(200, okEvent.status)
            assertTrue(okEvent.durationMs >= 0)
            assertNotNull(okEvent.requestId)
            assertTrue(okEvent.details.containsKey("reason"))
            assertEquals("cancellation", okEvent.details["reason"])

            val deniedEvent = recorded.events[1]
            assertEquals(Outcome.DENIED, deniedEvent.outcome)
            assertEquals(401, deniedEvent.status)

            val failEvent = recorded.events[2]
            assertEquals(Outcome.FAILURE, failEvent.outcome)
            assertEquals(500, failEvent.status) // default on exception
        }

    @Test
    fun auditedSetsAction() =
        testApplication {
            // route.audited("order.cancel") { ... }
            val recorded = RecordingSink()
            application {
                install(AuditPlugin) {
                    sink = recorded
                    actor { "user" }
                }
                routing {
                    route("/orders/{id}") {
                        audited("order.cancel") {
                            call.auditResource("order", call.parameters["id"] ?: "")
                            call.auditDetail("reason", "customer request")
                            call.respondText("cancelled")
                        }
                    }
                }
            }
            val response = client.get("/orders/7")
            assertEquals(HttpStatusCode.OK, response.status)
            val event = recorded.events.single()
            assertEquals("order.cancel", event.action)
            assertEquals("order:7", event.resource)
            assertEquals("customer request", event.details["reason"])
            assertEquals(Outcome.SUCCESS, event.outcome)
        }

    @Test
    fun redactsSensitiveDetails() =
        testApplication {
            val recorded = RecordingSink()
            application {
                install(AuditPlugin) {
                    sink = recorded
                    actor { "user" }
                    redact = setOf("custom")
                }
                routing {
                    get("/secret") {
                        call.auditDetail("password", "topsecret")
                        call.auditDetail("Authorization", "Bearer token")
                        call.auditDetail("CUSTOM", "hidden")
                        call.auditDetail("nested", mapOf("innerSecret" to "value"))
                        call.respondText("ok")
                    }
                }
            }
            client.get("/secret")
            val event = recorded.events.single()
            assertEquals("[redacted]", event.details["password"])
            assertEquals("[redacted]", event.details["Authorization"])
            assertEquals("[redacted]", event.details["CUSTOM"])
            val nested = event.details["nested"] as Map<*, *>
            assertEquals("[redacted]", nested["innerSecret"])
        }

    @Test
    fun requestIdValidation() =
        testApplication {
            val recorded = RecordingSink()
            application {
                install(AuditPlugin) {
                    sink = recorded
                    actor { "user" }
                }
                routing {
                    get("/") { call.respondText("ok") }
                }
            }
            val validId = "abc-123_XYZ"
            val pattern = Regex("[A-Za-z0-9_-]{1,64}")
            assertTrue(pattern.matches(validId))
            assertFalse(pattern.matches("a".repeat(65)))
            client.get("/") {
                header("X-Request-Id", validId)
            }
            val invalidId = "bad id"
            assertFalse(pattern.matches("bad\nid"))
            client.get("/") {
                header("X-Request-Id", invalidId)
            }
            client.get("/")
            // The third call had no header, so should generate UUID
            assertEquals(validId, recorded.events[0].requestId)
            assertTrue(recorded.events[1].requestId != invalidId)
            assertTrue(recorded.events[1].requestId.matches(Regex("[0-9a-f-]{36}")))
            assertTrue(recorded.events[2].requestId.matches(Regex("[0-9a-f-]{36}")))
        }

    @Test
    fun failurePolicyDenyResponds503() =
        testApplication {
            val failingSink =
                object : AuditSink {
                    override suspend fun write(event: AuditEvent): Unit = throw SinkFailureException()
                }
            var handlerRan = false
            application {
                install(AuditPlugin) {
                    sink = failingSink
                    actor { "user" }
                    failurePolicy = FailurePolicy.DENY
                }
                routing {
                    get("/deny") {
                        handlerRan = true
                        call.respondText("should not be sent")
                    }
                }
            }
            val response = client.get("/deny")
            assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
            assertFalse(handlerRan)
        }

    @Test
    fun failurePolicyDenyWritesCompletedEventToJsonLinesSink() =
        testApplication {
            val path = tempDir.resolve("deny-audit.log")
            val jsonSink = JsonLinesSink(path)
            application {
                install(AuditPlugin) {
                    sink = jsonSink
                    actor { "deny-user" }
                    failurePolicy = FailurePolicy.DENY
                }
                routing {
                    route("/orders/{id}") {
                        audited("order.cancel") {
                            call.auditResource("order", call.parameters["id"] ?: "")
                            call.respondText("cancelled")
                        }
                    }
                }
            }
            val response = client.get("/orders/5")
            assertEquals(HttpStatusCode.OK, response.status)

            val lines = Files.readAllLines(path)
            assertEquals(1, lines.size)
            val line = lines.single()
            assertTrue(line.contains("\"actor\":\"deny-user\""))
            assertTrue(line.contains("\"action\":\"order.cancel\""))
            assertTrue(line.contains("\"resource\":\"order:5\""))
            assertTrue(line.contains("\"outcome\":\"SUCCESS\""))
            assertTrue(line.contains("\"status\":200"))
            assertEquals(0, JsonLinesSink.verifyChain(path))
        }

    @Test
    fun failurePolicyContinueCallsOnSinkError() =
        testApplication {
            val failingSink =
                object : AuditSink {
                    override suspend fun write(event: AuditEvent): Unit = throw SinkFailureException()
                }
            var onSinkErrorCalled = false
            application {
                install(AuditPlugin) {
                    sink = failingSink
                    actor { "user" }
                    failurePolicy = FailurePolicy.CONTINUE
                    onSinkError = { _, _ -> onSinkErrorCalled = true }
                }
                routing {
                    get("/continue") {
                        call.respondText("ok")
                    }
                }
            }
            val response = client.get("/continue")
            assertEquals(HttpStatusCode.OK, response.status)
            assertTrue(onSinkErrorCalled)
        }
}
