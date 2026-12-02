package lab.proof

import IndexerRepository
import org.jetbrains.lincheck.Lincheck
import org.jetbrains.lincheck.LincheckAssertionError
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.concurrent.thread
import lab.fixed.Indexer as FixedIndexer
import lab.given.Indexer as GivenIndexer

@Tag("race-proof")
class RaceProofTest {
    private val TAG = "CUSTOM_CHECK"
    private var firstTrace: String? = null

    @Test
    fun checkTarget() {
        val target = requireNotNull(System.getProperty("kfd.target"))
        require(target in setOf("given", "fixed")) { "Unknown target: $target" }
        val failures = (1..100).count { defectReproduced(target) }
        println("RACE-PROOF: $failures/100 runs failed on $target/")
        firstTrace?.let { println("FIRST_TRACE: \n $it") }
        assertEquals(0, failures, "Counterexample found")
    }

    private fun defectReproduced(target: String): Boolean {
        try {
            Lincheck.runConcurrentTest(invocations = 1000) {
                val indexer: IndexerRepository = if (target == "given") GivenIndexer() else FixedIndexer()

                val firstWorker = thread {
                    indexer.record("A.kt", 3)
                }

                val secondWorker = thread {
                    indexer.record("B.kt", 5)
                }

                firstWorker.join()
                secondWorker.join()

                val snapshot = indexer.snapshot()
                val (lines, files) = snapshot.totalLines to snapshot.filesByExtension
                val expectedLines = 8L
                val expectedFiles = mapOf("kt" to 2)

                check(lines == expectedLines && files == expectedFiles) {
                    "$TAG: expected $expectedLines $expectedFiles, actual $lines $files"
                }
            }

            return false
        } catch (e: LincheckAssertionError) {
            val text = e.toString()

            if (!text.contains(TAG)) throw e
            if (firstTrace == null) firstTrace = text

            return true
        }
    }
}
