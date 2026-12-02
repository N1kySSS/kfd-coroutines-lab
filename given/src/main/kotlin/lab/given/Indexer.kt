package lab.given

import IndexerRepository
import Stats

class Indexer : IndexerRepository {
    private var totalLines = 0L
    private val filesByExtension = mutableMapOf<String, Int>()

    override fun record(path: String, lines: Int) {
        totalLines += lines

        val extension = path.substringAfterLast('.')

        synchronized(filesByExtension) {
            filesByExtension[extension] = filesByExtension.getOrDefault(extension, 0) + 1
        }
    }

    override fun snapshot(): Stats = Stats(totalLines, filesByExtension.toMap())
}
