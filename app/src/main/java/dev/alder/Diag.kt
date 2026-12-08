package dev.alder

/**
 * A small in-memory log of what the app did, in order, for reproducing a bug on a TV that can't be attached to a
 * debugger: open Settings › About › Diagnostics, photograph the lines, send them along. Static on purpose — entries
 * from before a screen was rebuilt are the interesting ones. Cheap: one formatted line per event, the last kept.
 */
internal object Diag {
    private const val LIMIT = 140
    private val lines = ArrayDeque<String>()
    private val started = System.currentTimeMillis()

    @Synchronized
    fun record(event: String) {
        val t = System.currentTimeMillis() - started
        lines.addLast("+${"%5.1f".format(t / 1000.0)}s  $event")
        while (lines.size > LIMIT) lines.removeFirst()
    }

    @Synchronized
    fun report(last: Int = 26): String {
        val failure = FailureLog.report().trim()
        val tail = lines.takeLast(last).joinToString("\n")
        return (if (failure.isEmpty()) "" else "$failure\n\n") + tail
    }
}
