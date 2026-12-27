package io.github.trysac.ktor_plugin_audit

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * An [AuditSink] that appends JSON lines to a file, each line containing an audit event
 * and a `prevHash` referencing the SHA-256 of the previous line, forming a tamper-evident chain.
 *
 * @property path the file path to write to
 */
public class JsonLinesSink(
    private val path: Path,
) : AuditSink {
    private val mutex: Mutex = Mutex()
    private var lastHash: String = GENESIS_HASH

    /**
     * Checks that the file can be opened for appending without writing a line.
     */
    override suspend fun probe() {
        mutex.withLock {
            Files.writeString(
                path,
                "",
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND,
            )
        }
    }

    /**
     * Writes the event as a JSON line with a prevHash. Thread-safe.
     */
    override suspend fun write(event: AuditEvent) {
        mutex.withLock {
            val eventJson = event.toJsonString()
            val line = buildJsonLine(eventJson, lastHash)
            Files.writeString(
                path,
                line + "\n",
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND,
            )
            lastHash = extractLineHash(line) ?: sha256(line)
        }
    }

    /**
     * Companion with chain verification.
     */
    public companion object {
        /**
         * Verifies the integrity of the hash chain in the given file.
         *
         * @param path path to the JSON lines file
         * @return 0 if the chain is intact; otherwise the 1-based line number of the first line
         *         whose `prevHash` does not match the hash of the previous line.
         */
        public fun verifyChain(path: Path): Int {
            val lines = Files.readAllLines(path, StandardCharsets.UTF_8)
            var expectedPrevHash = GENESIS_HASH
            var firstBadLine = 0
            for (i in lines.indices) {
                val line = lines[i]
                val prevHash = extractPrevHash(line)
                val hash = extractLineHash(line)
                val content = lineWithoutHashField(line)
                if (prevHash != expectedPrevHash || hash == null || hash != sha256(content)) {
                    firstBadLine = i + 1
                    break
                }
                expectedPrevHash = hash
            }
            return firstBadLine
        }
    }
}
