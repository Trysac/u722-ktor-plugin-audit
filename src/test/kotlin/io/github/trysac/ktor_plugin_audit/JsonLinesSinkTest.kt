package io.github.trysac.ktor_plugin_audit

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.UUID

class JsonLinesSinkTest {
    @TempDir
    lateinit var tempDir: Path

    @Suppress("LongParameterList")
    private fun createEvent(
        id: String = UUID.randomUUID().toString(),
        at: Instant = Instant.now(),
        actor: String = "user",
        action: String = "test",
        resource: String? = null,
        outcome: Outcome = Outcome.SUCCESS,
        status: Int? = 200,
        durationMs: Long = 10,
        requestId: String = "req-1",
        details: Map<String, Any?> = emptyMap(),
    ) = AuditEvent(
        id = id,
        at = at,
        actor = actor,
        action = action,
        resource = resource,
        outcome = outcome,
        status = status,
        durationMs = durationMs,
        requestId = requestId,
        details = details,
    )

    @Test
    fun writesValidChain() =
        runBlocking {
            val path = tempDir.resolve("audit.log")
            val sink = JsonLinesSink(path)
            val events = (1..5).map { createEvent(id = "id-$it") }
            events.forEach { sink.write(it) }

            assertEquals(0, JsonLinesSink.verifyChain(path))
            val lines = Files.readAllLines(path)
            assertEquals(5, lines.size)
        }

    @Test
    fun verifyChainDetectsTampering() =
        runBlocking {
            val path = tempDir.resolve("audit.log")
            val sink = JsonLinesSink(path)
            val events = (1..3).map { createEvent(id = "id-$it") }
            events.forEach { sink.write(it) }

            val originalLines = Files.readAllLines(path)

            // Modify second line
            val lines = originalLines.toMutableList()
            lines[1] = lines[1].replace("\"id\":\"id-2\"", "\"id\":\"tampered\"")
            Files.write(path, lines)
            assertEquals(2, JsonLinesSink.verifyChain(path)) // line 2 hash mismatch

            // Remove second line
            val lines2 = originalLines.toMutableList()
            lines2.removeAt(1)
            Files.write(path, lines2)
            assertEquals(2, JsonLinesSink.verifyChain(path)) // now line 2 is original line 3 with mismatched prevHash

            // Move third line to front
            val lines3 = originalLines.toMutableList()
            val moved = lines3.removeAt(2)
            lines3.add(0, moved)
            Files.write(path, lines3)
            assertEquals(1, JsonLinesSink.verifyChain(path)) // first line's prevHash mismatch
        }

    @Test
    fun verifyChainIgnoresHashLikeDetailKeys() =
        runBlocking {
            val path = tempDir.resolve("audit-details.log")
            val sink = JsonLinesSink(path)
            val hashLike = "a".repeat(64)
            val events =
                listOf(
                    createEvent(
                        id = "id-1",
                        details = mapOf("hash" to hashLike, "prevHash" to hashLike),
                    ),
                    createEvent(
                        id = "id-2",
                        details =
                            mapOf(
                                "hash" to "X",
                                "nested" to mapOf("hash" to hashLike, "prevHash" to "something"),
                            ),
                    ),
                )
            events.forEach { sink.write(it) }

            assertEquals(0, JsonLinesSink.verifyChain(path))
            val lines = Files.readAllLines(path)
            assertEquals(2, lines.size)
            assertFalse(extractLineHash(lines[0]) == hashLike)
            assertFalse(extractPrevHash(lines[0]) == hashLike)
        }
}
