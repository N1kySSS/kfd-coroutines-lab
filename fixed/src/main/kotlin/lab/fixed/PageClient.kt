package lab.fixed

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.coroutines.cancellation.CancellationException

data class FileEntry(val path: String, val lines: Int)

data class Page(val entries: List<FileEntry>, val next: Int?)

data class PageException(val page: Int) : Exception("Страница $page не загрузилась")

val defaultPages: Map<Int, Page> = mapOf(
    1 to Page(
        entries = listOf(
            FileEntry("README.md", 30),
            FileEntry("src/Main.kt", 12)
        ),
        next = 2
    ),

    2 to Page(
        entries = listOf(
            FileEntry("src/Parser.kt", 7),
            FileEntry("logo.svg", 40),
            FileEntry("src/Report.kt", 5)
        ),
        next = 3
    ),

    3 to Page(
        entries = listOf(
            FileEntry("src/Cache.kt", 9),
            FileEntry("notes.txt", 4)
        ),
        next = null
    )
)

class PageClient(private val pages: Map<Int, Page> = defaultPages) {
    var failOnPage2 = false
    var pageTwoStarted: CompletableDeferred<Unit>? = null
    var pageTwoGate: CompletableDeferred<Unit>? = null

    val requestedPages = mutableListOf<Int>()

    suspend fun loadPage(number: Int): Page {
        requestedPages.add(number)

        if (number == 2) {
            if (failOnPage2) {
                throw Exception("Ошибка чтения страницы 2")
            }

            pageTwoStarted?.complete(Unit)
            pageTwoGate?.await()
        }

        return pages.getValue(number)
    }

    fun fileFlow(startPage: Int = 1): Flow<FileEntry> = flow {
        var next: Int? = startPage

        while (next != null) {
            val page = try {
                loadPage(next)
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                throw PageException(next)
            }

            for (file in page.entries) {
                emit(file)
            }

            next = page.next
        }
    }
}
