package lab.fixed

import Stats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

enum class ImportStatus {
    NOT_STARTED,
    RUNNING,
    DONE,
    ERROR,
    CANCELLED
    ;
}

data class ImportProgress(
    val status: ImportStatus,
    val files: Int,
    val lines: Long,
    val failedPage: Int? = null,
)

class ImportRun(
    private val client: PageClient = PageClient(),
    private val extension: String,
    private val limit: Int
) {
    init {
        require(limit > 0) { "Лимит должен быть положительным" }
    }

    private val indexer = Indexer()

    private val _progress = MutableStateFlow(ImportProgress(ImportStatus.NOT_STARTED, 0, 0))
    val progress: StateFlow<ImportProgress> = _progress

    fun start(scope: CoroutineScope): Job {
        return scope.launch { run(1) }
    }

    fun resume(scope: CoroutineScope): Job {
        val page = _progress.value.failedPage

        check(page != null) { "Нет сбойной страницы, продолжать нечего" }

        return scope.launch { run(page) }
    }

    fun restart(): ImportRun {
        return ImportRun(client, extension, limit)
    }

    private fun countFiles(stats: Stats): Int {
        return stats.filesByExtension.values.sum()
    }

    private suspend fun run(startPage: Int) {
        val before = indexer.snapshot()
        val remaining = limit - countFiles(before)

        _progress.value = ImportProgress(ImportStatus.RUNNING, countFiles(before), before.totalLines, null)

        try {
            if (remaining > 0) {
                client.fileFlow(startPage)
                    .filter { it.path.endsWith(".$extension") }
                    .take(remaining)
                    .collect { record ->
                        indexer.record(record.path, record.lines)

                        val now = indexer.snapshot()

                        _progress.value =
                            ImportProgress(ImportStatus.RUNNING, countFiles(now), now.totalLines)
                    }
            }

            val end = indexer.snapshot()

            _progress.value = ImportProgress(ImportStatus.DONE, countFiles(end), end.totalLines)
        } catch (exception: CancellationException) {
            _progress.value = _progress.value.copy(status = ImportStatus.CANCELLED)
            throw exception
        } catch (exception: PageException) {
            _progress.value = _progress.value.copy(status = ImportStatus.ERROR, failedPage = exception.page)
        }
    }
}
