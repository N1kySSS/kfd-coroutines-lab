package lab.proof

import IndexerRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.concurrent.thread
import lab.fixed.Indexer as FixedIndexer
import lab.given.Indexer as GivenIndexer

class ThroughputTest {
    private val parts = makeInput()
    private val allItems = parts.flatten()

    private fun runWithThreads(
        indexer: IndexerRepository,
        chunks: List<List<Pair<String, Int>>>,
    ): Long {
        val start = System.nanoTime()

        val workers = chunks.map { chunk ->
            thread {
                for ((path, lines) in chunk) {
                    indexer.record(path, lines)
                }
            }
        }

        workers.forEach { it.join() }

        return (System.nanoTime() - start) / 1_000_000
    }

    private fun measureGiven8() = runWithThreads(GivenIndexer(), parts)
    private fun measureFixed8() = runWithThreads(FixedIndexer(), parts)
    private fun measureFixed1() = runWithThreads(FixedIndexer(), listOf(allItems))

    private fun median(times: List<Long>): Long = times.sorted()[times.size / 2]

    @Test
    fun fixedMatchesSequential() {
        var expectedLines = 0L
        val expectedFiles = mutableMapOf<String, Int>()

        for ((path, lines) in allItems) {
            expectedLines += lines

            val ext = path.substringAfterLast('.')

            expectedFiles[ext] = expectedFiles.getOrDefault(ext, 0) + 1
        }

        val indexer = FixedIndexer()

        val workers = parts.map { chunk ->
            thread { for ((path, lines) in chunk) indexer.record(path, lines) }
        }

        workers.forEach { it.join() }

        val result = indexer.snapshot()

        assertEquals(expectedLines, result.totalLines)
        assertEquals(expectedFiles, result.filesByExtension)
    }

    @Test
    fun measureThroughput() {
        repeat(3) {
            measureGiven8()
            measureFixed8()
            measureFixed1()
        }

        val given8 = mutableListOf<Long>()
        val fixed8 = mutableListOf<Long>()
        val fixed1 = mutableListOf<Long>()

        for (round in 1..5) {
            if (round % 2 == 1) {
                given8.add(measureGiven8())
                fixed8.add(measureFixed8())
                fixed1.add(measureFixed1())
            } else {
                fixed1.add(measureFixed1())
                fixed8.add(measureFixed8())
                given8.add(measureGiven8())
            }
        }

        println("Процессоров: ${Runtime.getRuntime().availableProcessors()}")
        println("ОС: ${System.getProperty("os.name")}, JDK: ${System.getProperty("java.version")}")
        println("Вход: $FILES элементов, SEED=$SEED")
        println("given/, 8 потоков: ${given8.joinToString(" ")}; медиана ${median(given8)}")
        println("fixed/, 8 потоков: ${fixed8.joinToString(" ")}; медиана ${median(fixed8)}")
        println("fixed/, 1 поток: ${fixed1.joinToString(" ")}; медиана ${median(fixed1)}")
    }
}
