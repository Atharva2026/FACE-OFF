package com.faceoff.core

/** Plain text, one race per file, so a log can be read, diffed and used as a golden test. */
object RaceLogCodec {
    private const val HEAD = "faceoff 1"
    private const val TAIL = "end"

    fun encode(log: RaceLog): String = buildString {
        appendLine(HEAD)
        appendLine("seed ${log.seed}")
        appendLine("hurdles " + log.hurdles.joinToString(" ") { "${it.appears}:${it.deadline}" })
        for (l in log.lanes) {
            val s = l.settings
            appendLine("lane ${s.on} ${s.offRatio} ${s.lockMs} ${s.leadMs} ${l.handicapMs} ${l.input.replace('\n', ' ')}")
            appendLine("signal " + l.signal.joinToString(" ") { "${it.t}:${it.v}" })
        }
        append(TAIL)                                     // a file cut short has no end, and is rejected
    }

    /** null if the text is not a complete race log. */
    fun decode(text: String): RaceLog? = runCatching {
        val lines = text.lines().filter { it.isNotBlank() }
        require(lines.first() == HEAD && lines.last() == TAIL)
        val seed = lines[1].removePrefix("seed ").toInt()
        fun pairs(line: String, key: String) = line.removePrefix(key).trim().split(' ').filter { it.isNotEmpty() }.map { it.split(':') }
        val hurdles = pairs(lines[2], "hurdles").map { Hurdle(it[0].toLong(), it[1].toLong()) }
        val lanes = lines.drop(3).dropLast(1).chunked(2).map { (a, b) ->
            val f = a.split(' ', limit = 7)
            require(f[0] == "lane" && b.startsWith("signal"))
            LaneLog(f[6], Settings(f[1].toFloat(), f[2].toFloat(), f[3].toLong(), f[4].toInt()),
                pairs(b, "signal").map { Sample(it[0].toLong(), it[1].toFloat()) }, f[5].toLong())
        }
        require(lanes.isNotEmpty())
        RaceLog(seed, hurdles, lanes)
    }.getOrNull()
}
