interface IndexerRepository {
    fun record(path: String, lines: Int)

    fun snapshot(): Stats
}
