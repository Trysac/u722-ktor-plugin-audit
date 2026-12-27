package io.github.trysac.ktor_plugin_audit

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.UUID

class ConcurrencyTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun concurrentWritesProduceIntactChain() =
        runBlocking {
            val path = tempDir.resolve("audit.log")
            val sink = JsonLinesSink(path)
            val jobs =
                (1..200).map { i ->
                    async(Dispatchers.IO) {
                        sink.write(
                            AuditEvent(
                                id = UUID.randomUUID().toString(),
                                at = Instant.now(),
                                actor = "user",
                                action = "action-$i",
                                resource = null,
                                outcome = Outcome.SUCCESS,
                                status = 200,
                                durationMs = 1,
                                requestId = "req-$i",
                                details = emptyMap(),
                            ),
                        )
                    }
                }
            jobs.awaitAll()

            val lines = Files.readAllLines(path)
            assertEquals(200, lines.size)
            assertEquals(0, JsonLinesSink.verifyChain(path))
        }
}
