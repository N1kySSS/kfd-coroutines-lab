package lab.fixed

import IndexerRepository
import Stats

class Indexer : IndexerRepository {
    private val lock = Any()
    private var totalLines = 0L
    private val filesByExtension = mutableMapOf<String, Int>()

    override fun record(path: String, lines: Int) {
        val extension = path.substringAfterLast('.')

        synchronized(lock) {
            totalLines += lines
            filesByExtension[extension] = filesByExtension.getOrDefault(extension, 0) + 1
        }
    }

    override fun snapshot(): Stats = synchronized(lock) {
        Stats(totalLines, filesByExtension.toMap())
    }
}
