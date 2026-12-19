package com.filome.server.streaming

data class ByteRange(
    val start: Long,
    val end: Long,
) {
    init {
        require(start >= 0L) { "Range start must be >= 0" }
        require(end >= start) { "Range end must be >= start" }
    }

    val length: Long
        get() = end - start + 1L
}

sealed interface RangeParseResult {
    data object NoRange : RangeParseResult
    data class Satisfiable(val range: ByteRange) : RangeParseResult
    data object Unsatisfiable : RangeParseResult
}

object ByteRangeParser {
    private const val BYTES_PREFIX = "bytes="

    fun parse(rangeHeader: String?, fileSize: Long): RangeParseResult {
        if (rangeHeader.isNullOrBlank()) return RangeParseResult.NoRange

        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith(BYTES_PREFIX, ignoreCase = true)) {
            return RangeParseResult.Unsatisfiable
        }

        val spec = trimmed.substring(BYTES_PREFIX.length).trim()
        if (spec.isEmpty()) return RangeParseResult.Unsatisfiable
        if (fileSize <= 0L) return RangeParseResult.Unsatisfiable

        // shortcut: multi-range requests fall back to full 200 OK; upgrade to multipart/byteranges if a client requires it
        if (spec.contains(',')) {
            return RangeParseResult.NoRange
        }

        val dashIndex = spec.indexOf('-')
        if (dashIndex == -1 || spec.indexOf('-', dashIndex + 1) != -1) {
            return RangeParseResult.Unsatisfiable
        }

        val startPart = spec.substring(0, dashIndex).trim()
        val endPart = spec.substring(dashIndex + 1).trim()
        if (startPart.isEmpty() && endPart.isEmpty()) {
            return RangeParseResult.Unsatisfiable
        }

        // Suffix range: bytes=-<suffixLength>
        if (startPart.isEmpty()) {
            val suffixLength = parseUnsignedLong(endPart) ?: return RangeParseResult.Unsatisfiable
            if (suffixLength <= 0L) return RangeParseResult.Unsatisfiable
            val start = (fileSize - suffixLength).coerceAtLeast(0L)
            return RangeParseResult.Satisfiable(ByteRange(start = start, end = fileSize - 1L))
        }

        val start = parseUnsignedLong(startPart) ?: return RangeParseResult.Unsatisfiable
        if (start >= fileSize) return RangeParseResult.Unsatisfiable

        // Open-ended range: bytes=<start>-
        if (endPart.isEmpty()) {
            return RangeParseResult.Satisfiable(ByteRange(start = start, end = fileSize - 1L))
        }

        // Explicit range: bytes=<start>-<end> (clamped to EOF per RFC 9110)
        val requestedEnd = parseUnsignedLong(endPart) ?: return RangeParseResult.Unsatisfiable
        if (start > requestedEnd) return RangeParseResult.Unsatisfiable

        val clampedEnd = minOf(requestedEnd, fileSize - 1L)
        return RangeParseResult.Satisfiable(ByteRange(start = start, end = clampedEnd))
    }

    private fun parseUnsignedLong(raw: String): Long? {
        if (raw.isEmpty() || raw.any { !it.isDigit() }) return null
        return raw.toLongOrNull()
    }
}
