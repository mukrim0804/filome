package com.filome.server.subtitle

import com.filome.server.model.MediaCodecInfo
import com.filome.server.model.SubtitleTrackInfo

interface SubtitleRepository {
    fun listSubtitles(mediaId: String): List<SubtitleTrackInfo>
    fun loadSubtitleWebVtt(mediaId: String, trackId: String): String?
}

object EmptySubtitleRepository : SubtitleRepository {
    override fun listSubtitles(mediaId: String): List<SubtitleTrackInfo> = emptyList()
    override fun loadSubtitleWebVtt(mediaId: String, trackId: String): String? = null
}

object SrtToWebVttConverter {
    private val SRT_TIMESTAMP_LINE = Regex(
        """^(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})(.*)$""",
    )
    private val SCRIPT_OR_STYLE_BLOCK = Regex("""<(script|style)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val HTML_TAG = Regex("""<(/?)([a-zA-Z0-9]+)(?:\s[^>]*)?>""")
    private val SAFE_VTT_TAGS = setOf("i", "b", "u")
    private val ASS_OVERRIDE_TAGS = Regex("""\{[^}]*\}""")
    private val ASS_TIME = Regex("""^(\d{1,2}):(\d{2}):(\d{2})\.(\d{1,2})$""")

    fun convert(rawContent: String, format: String): String = when (format.trim().lowercase()) {
        "vtt", "webvtt" -> fromVtt(rawContent)
        "ass", "ssa" -> fromAss(rawContent)
        else -> fromSrt(rawContent)
    }

    fun fromSrt(srtContent: String): String {
        val normalized = normalizeNewlines(srtContent)
        val lines = normalized.split('\n')
        val out = StringBuilder("WEBVTT\n\n")

        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty()) {
                i++
                continue
            }

            // Skip optional numeric cue index line when the next line is a timestamp.
            if (line.all { it.isDigit() } && i + 1 < lines.size && SRT_TIMESTAMP_LINE.matches(lines[i + 1].trim())) {
                i++
                continue
            }

            val tsMatch = SRT_TIMESTAMP_LINE.matchEntire(line)
            if (tsMatch != null) {
                out.append(formatVttTimestampRange(tsMatch)).append('\n')
                i++
                while (i < lines.size && lines[i].trim().isNotEmpty()) {
                    out.append(sanitizeCueText(lines[i])).append('\n')
                    i++
                }
                out.append('\n')
            } else {
                i++
            }
        }
        return out.toString()
    }

    fun fromVtt(vttContent: String): String {
        val normalized = normalizeNewlines(vttContent).trimStart()
        val body = if (normalized.startsWith("WEBVTT", ignoreCase = true)) {
            normalized.substringAfter('\n', "")
        } else {
            normalized
        }
        val out = StringBuilder("WEBVTT\n")
        for (line in body.split('\n')) {
            if (line.contains("-->")) {
                out.append(line.trim()).append('\n')
            } else {
                out.append(sanitizeCueText(line)).append('\n')
            }
        }
        return out.toString()
    }

    fun fromAss(assContent: String): String {
        val normalized = normalizeNewlines(assContent)
        val out = StringBuilder("WEBVTT\n\n")
        var startCol = 1
        var endCol = 2
        var textCol = 9
        var inEvents = false

        for (rawLine in normalized.split('\n')) {
            val line = rawLine.trim()
            if (line.startsWith('[')) {
                inEvents = line.equals("[Events]", ignoreCase = true)
                continue
            }
            if (!inEvents) continue

            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                cols.indexOf("start").takeIf { it >= 0 }?.let { startCol = it }
                cols.indexOf("end").takeIf { it >= 0 }?.let { endCol = it }
                cols.indexOf("text").takeIf { it >= 0 }?.let { textCol = it }
                continue
            }

            if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val payload = line.substringAfter(':').trimStart()
                val parts = payload.split(',', limit = textCol + 1)
                if (parts.size <= maxOf(startCol, endCol, textCol)) continue

                val startVtt = convertAssTime(parts[startCol].trim()) ?: continue
                val endVtt = convertAssTime(parts[endCol].trim()) ?: continue
                val cleanedText = parts[textCol]
                    .replace(ASS_OVERRIDE_TAGS, "")
                    .replace("\\N", "\n")
                    .replace("\\n", "\n")
                    .replace("\\h", " ")
                    .split('\n')
                    .joinToString("\n") { sanitizeCueText(it).trim() }
                    .trim()

                if (cleanedText.isNotEmpty()) {
                    out.append(startVtt).append(" --> ").append(endVtt).append('\n')
                    out.append(cleanedText).append("\n\n")
                }
            }
        }

        return out.toString()
    }

    private fun normalizeNewlines(raw: String): String =
        raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')

    private fun formatVttTimestampRange(match: MatchResult): String {
        val sh = match.groupValues[1].padStart(2, '0')
        val sm = match.groupValues[2]
        val ss = match.groupValues[3]
        val sms = match.groupValues[4].padEnd(3, '0')
        val eh = match.groupValues[5].padStart(2, '0')
        val em = match.groupValues[6]
        val es = match.groupValues[7]
        val ems = match.groupValues[8].padEnd(3, '0')
        val trailing = match.groupValues[9].trimEnd()
        return "$sh:$sm:$ss.$sms --> $eh:$em:$es.$ems$trailing"
    }

    private fun convertAssTime(raw: String): String? {
        val m = ASS_TIME.matchEntire(raw) ?: return null
        val h = m.groupValues[1].padStart(2, '0')
        val min = m.groupValues[2]
        val sec = m.groupValues[3]
        val ms = m.groupValues[4].padEnd(3, '0')
        return "$h:$min:$sec.$ms"
    }

    private fun sanitizeCueText(line: String): String {
        val withoutBlocks = SCRIPT_OR_STYLE_BLOCK.replace(line, "")
        return HTML_TAG.replace(withoutBlocks) { match ->
            val slash = match.groupValues[1]
            val tag = match.groupValues[2].lowercase()
            if (tag in SAFE_VTT_TAGS) "<$slash$tag>" else ""
        }
    }
}

object CodecCompatibility {
    fun evaluate(
        containerMime: String,
        videoMime: String?,
        audioMime: String?,
        audioChannels: Int = 0,
        embeddedSubtitleCount: Int = 0,
    ): MediaCodecInfo {
        val v = videoMime?.trim()?.lowercase()
        val a = audioMime?.trim()?.lowercase()
        val c = containerMime.trim().lowercase()

        val videoSupported = when {
            v == null -> true
            v.contains("avc") || v.contains("h264") -> true
            v.contains("vp8") || v.contains("vp9") || v.contains("av01") -> true
            v.contains("hevc") || v.contains("h265") -> true
            else -> false
        }

        val audioSupported = when {
            a == null -> true
            a.contains("ac3") || a.contains("eac3") || a.contains("dts") || a.contains("true-hd") || a.contains("truehd") -> false
            a.contains("mp4a") || a.contains("aac") || a.contains("opus") || a.contains("vorbis") || a.contains("mpeg") || a.contains("flac") -> true
            else -> false
        }

        val notes = mutableListOf<String>()
        if (!audioSupported && a != null) {
            notes.add("Audio codec ($a) is not natively decoded by standard browsers; use Open in VLC (.m3u).")
        }
        if (v != null && (v.contains("hevc") || v.contains("h265"))) {
            notes.add("HEVC/x265 plays in Chrome/Edge/Safari with HW decode; Firefox may require VLC.")
        } else if (!videoSupported && v != null) {
            notes.add("Video codec ($v) is not supported in browser Direct Play; use Open in VLC (.m3u).")
        }
        if (c.contains("matroska")) {
            notes.add("MKV container is not supported natively in Firefox.")
        }

        return MediaCodecInfo(
            videoCodec = videoMime,
            audioCodec = audioMime,
            audioChannels = audioChannels,
            browserVideoLikelySupported = videoSupported,
            browserAudioLikelySupported = audioSupported,
            embeddedSubtitleCount = embeddedSubtitleCount,
            note = notes.joinToString(" ").ifEmpty { null },
        )
    }
}
