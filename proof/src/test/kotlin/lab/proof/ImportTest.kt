package lab.proof

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import lab.fixed.FileEntry
import lab.fixed.ImportProgress
import lab.fixed.ImportRun
import lab.fixed.ImportStatus
import lab.fixed.Page
import lab.fixed.PageClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ImportTest {
    @Test
    fun coldFlow() = runBlocking {
        val client = PageClient()
        val flow = client.fileFlow()

        assertEquals(emptyList<Int>(), client.requestedPages)

        flow.toList()
        assertEquals(listOf(1, 2, 3), client.requestedPages)

        client.requestedPages.clear()
        flow.toList()
        assertEquals(listOf(1, 2, 3), client.requestedPages)
    }

    @Test
    fun ktLimit3() = runBlocking {
        val client = PageClient()
        val run = ImportRun(client, "kt", 3)

        run.start(this).join()

        println("Default start: requests=${client.requestedPages}, state=${run.progress.value}")

        assertEquals(ImportProgress(ImportStatus.DONE, 3, 24), run.progress.value)
        assertEquals(listOf(1, 2), client.requestedPages)
    }

    @Test
    fun javaLimit3() = runBlocking {
        val client = PageClient()
        val run = ImportRun(client, "java", 3)

        run.start(this).join()

        assertEquals(ImportProgress(ImportStatus.DONE, 0, 0), run.progress.value)
        assertEquals(listOf(1, 2, 3), client.requestedPages)
    }

    @Test
    fun lateObserver() = runBlocking {
        val client = PageClient()
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()

        client.pageTwoStarted = started
        client.pageTwoGate = gate

        val run = ImportRun(client, "kt", 3)
        val job = run.start(this)

        started.await()

        val firstValue = run.progress.first()
        assertEquals(ImportProgress(ImportStatus.RUNNING, 1, 12), firstValue)

        gate.complete(Unit)
        job.join()

        assertEquals(ImportProgress(ImportStatus.DONE, 3, 24), run.progress.value)
        assertEquals(listOf(1, 2), client.requestedPages)
    }

    @Test
    fun pageError() = runBlocking {
        val client = PageClient()

        client.failOnPage2 = true

        val run = ImportRun(client, "kt", 3)

        run.start(this).join()

        assertEquals(ImportProgress(ImportStatus.ERROR, 1, 12, 2), run.progress.value)
        assertEquals(listOf(1, 2), client.requestedPages)
    }

    @Test
    fun cancelWhileWaiting() = runBlocking {
        val client = PageClient()
        val started = CompletableDeferred<Unit>()

        client.pageTwoStarted = started
        client.pageTwoGate = CompletableDeferred()

        val run = ImportRun(client, "kt", 3)
        val job = run.start(this)

        started.await()
        println("Cancelled start, before Stop: state=${run.progress.value}")
        job.cancel()
        job.join()
        println("Cancelled, after Stop: requests=${client.requestedPages}, state=${run.progress.value}, isCancelled=${job.isCancelled}")

        assertEquals(ImportProgress(ImportStatus.CANCELLED, 1, 12), run.progress.value)
        assertEquals(listOf(1, 2), client.requestedPages)
        assertTrue(job.isCancelled)
    }

    @Test
    fun resumeAfterError() = runBlocking {
        val client = PageClient()

        client.failOnPage2 = true

        val run = ImportRun(client, "kt", 3)

        run.start(this).join()

        client.failOnPage2 = false
        run.resume(this).join()

        assertEquals(ImportProgress(ImportStatus.DONE, 3, 24), run.progress.value)
        assertEquals(listOf(1, 2, 2), client.requestedPages)
    }

    @Test
    fun restartAfterCancel() = runBlocking {
        val client = PageClient()
        val started = CompletableDeferred<Unit>()

        client.pageTwoStarted = started
        client.pageTwoGate = CompletableDeferred()

        val first = ImportRun(client, "kt", 3)
        val job = first.start(this)

        started.await()
        job.cancel()
        job.join()

        client.pageTwoGate = null

        val second = first.restart()

        second.start(this).join()

        assertEquals(ImportProgress(ImportStatus.DONE, 3, 24), second.progress.value)
        assertEquals(listOf(1, 2, 1, 2), client.requestedPages)
    }

    @Test
    fun twoOfThree() = runBlocking {
        val pages = mapOf(
            1 to Page(listOf(FileEntry("Util.kt", 10), FileEntry("a.txt", 3)), 2),
            2 to Page(listOf(FileEntry("b.md", 8)), 3),
            3 to Page(listOf(FileEntry("Tail.kt", 6)), null)
        )

        val client = PageClient(pages)
        val run = ImportRun(client, "kt", 3)

        run.start(this).join()

        assertEquals(ImportProgress(ImportStatus.DONE, 2, 16), run.progress.value)
        assertEquals(listOf(1, 2, 3), client.requestedPages)
    }
}
