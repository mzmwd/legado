package io.legado.app.model.localBook

import io.legado.app.data.entities.TxtTocRule
import org.apache.commons.text.StringEscapeUtils
import java.io.BufferedWriter
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.text.Normalizer

/**
 * 统一 TXT 目录规则的本地实现：
 * - 统一编码为 UTF-8（带 BOM）与 LF 换行
 * - 章节标题行规范为 `第0001章　原章节标题`（从 1 连续编号，全角空格分隔）
 * - 原章号、卷次、番外和合章保留在原标题里，章号与章名间使用单个普通空格
 */
object UnifiedTxtTocNormalizer {

    const val UNIFIED_RULE_ID = -1000L
    const val UNIFIED_RULE_NAME = "统一 TXT 目录"
    const val UNIFIED_RULE_REGEX = "(?m)^第[0-9]{4}章　[^\\r\\n\\u0085\\u2028\\u2029]+$"
    const val UNIFIED_RULE_REPLACEMENT = "String(result).replace(/^第[0-9]{4}章　/, \"\").trim()"
    const val UNIFIED_RULE_EXAMPLE = "第0001章　原章节标题"
    const val UNIFIED_RULE_SERIAL_NUMBER = -1000

    val UNIFIED_TOC_URL = "$UNIFIED_RULE_REGEX${TextFile.spaceChars}$UNIFIED_RULE_REPLACEMENT"

    private const val MAX_HEADINGS = 9999
    private const val DETECT_SAMPLE_BYTES = 64 * 1024
    private const val MAX_ENTITY_DECODE_PASSES = 8

    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val UTF16_LE_BOM = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
    private val UTF16_BE_BOM = byteArrayOf(0xFE.toByte(), 0xFF.toByte())

    private const val NUMBER = "[0-9０-９零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟廿卅]+"
    private const val SPACE = "[ \\t\\u3000]*"
    private const val SPAN = "$NUMBER(?:$SPACE[-~～—至、]$SPACE$NUMBER)?"
    private const val PART = "第$SPACE$SPAN$SPACE[章节卷集回篇部话]"
    private const val VOLUME_CONTEXT = "(?:正文卷|番外卷|第$SPACE$NUMBER${SPACE}卷)[ \\t\\u3000]+"
    private const val NAMED_PART = "序章|楔子|前言|后记|尾声|终章|番外|外传|序言"
    private const val BRACKET = "[【\\[〔(（「『《]?"

    private val MARKER = Regex("^第([0-9]{4})章　([^\\r\\n\\u0085\\u2028\\u2029]+)$")
    private val NUMERIC_LABEL = Regex("^(?:[0-9０-９]{1,4})[.．、](?![0-9０-９])")
    private val CHAPTER_LABEL = Regex("^(?:(?:$VOLUME_CONTEXT)?$PART|$NUMBER[章节])")
    private val SPECIAL_LABEL = Regex("^(?:$NAMED_PART)(?:$NUMBER)?(?=$|[ \\t\\u00a0\\u3000:：—（(.．、。])")
    private val CANDIDATE = Regex("^$BRACKET(?:(?:$VOLUME_CONTEXT)?$PART|$NUMBER[章节]).{0,90}$")
    private val LEADING_PRIMARY_LABEL = Regex("^$BRACKET(?:(?:$VOLUME_CONTEXT)?$PART|$NUMBER[章节])[】\\]〕)）」』》]?")
    private val ENTITY = Regex("&(?:#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[A-Za-z][A-Za-z0-9]{1,31});")
    private val SEPARATOR = Regex("^[ \\t\\u00a0\\u3000\\-—_、.,，。:：•·◆◇■□★☆\\ufffd\\ue000-\\uf8ff]+")
    private val LINE_BREAK = Regex("[\\r\\n\\u0085\\u2028\\u2029]")

    // 避免把正文常见短语误识别为章节标题（如“第一节课”“第一节结束”“第一部分”“一节车厢”）
    private val PROSE_PART_GUARD = Regex(
        "^$BRACKET(?:$VOLUME_CONTEXT)?第$SPACE$SPAN$SPACE(?:节(?:课|车厢|电池|结束|下课|上课|自习|晚自习)|集(?:合|和|团)|部(?:分|门|落|队|游|赛)|篇(?:张|幅)|回(?:合|来|事|去|答))"
    )
    private val BARE_SECTION_PROSE_GUARD = Regex("^${NUMBER}节(?![\\s\\u3000\\u00a0:：、.．\\-—（(【\\[]|$)")
    private val MULTI_SENTENCE_GUARD = Regex("。\\s*\\S")
    private val PROSE_QUOTE_END_GUARD = Regex("。[”’」』\"]$")
    private val PROSE_DIALOGUE_GUARD = Regex(":[“「『\"]")

    private enum class CandidateKind {
        PRIMARY,
        SPECIAL,
        NUMERIC,
    }

    private data class CandidateLine(
        val lineIndex: Int,
        val kind: CandidateKind,
        val normalizedTitle: String,
    )

    private data class DecodedText(
        val text: String,
        val charsetName: String,
    )

    sealed class NormalizeResult {
        data class Normalized(
            val lines: List<String>,
            val headingCount: Int,
            val sourceCharset: String,
        ) : NormalizeResult() {
            fun writeUtf8BomLf(output: OutputStream) {
                output.write(UTF8_BOM)
                val writer = BufferedWriter(OutputStreamWriter(output, StandardCharsets.UTF_8))
                lines.forEachIndexed { index, line ->
                    if (index > 0) {
                        writer.write('\n'.code)
                    }
                    writer.write(line)
                }
                writer.flush()
            }

            fun toUtf8BomLfBytes(): ByteArray {
                val out = ByteArrayOutputStream()
                writeUtf8BomLf(out)
                return out.toByteArray()
            }
        }

        data class AlreadyUnified(
            val headingCount: Int,
        ) : NormalizeResult()

        data class Skipped(
            val reason: String,
        ) : NormalizeResult()
    }

    fun defaultUnifiedTocRule(): TxtTocRule = TxtTocRule(
        id = UNIFIED_RULE_ID,
        name = UNIFIED_RULE_NAME,
        rule = UNIFIED_RULE_REGEX,
        replacement = UNIFIED_RULE_REPLACEMENT,
        example = UNIFIED_RULE_EXAMPLE,
        serialNumber = UNIFIED_RULE_SERIAL_NUMBER,
        enable = true,
    )

    fun isTxtFileName(fileName: String): Boolean {
        return fileName.endsWith(".txt", ignoreCase = true)
    }

    fun selectUnifiedTocRule(sample: String, enabledRules: List<TxtTocRule>): TxtTocRule? {
        if (!hasSequentialUnifiedMarkersPrefix(sample)) return null
        return enabledRules.firstOrNull { it.rule == UNIFIED_RULE_REGEX }
    }

    fun hasSequentialUnifiedMarkersPrefix(sample: String): Boolean {
        if (sample.isEmpty()) return false
        val normalized = sample.removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
        var expected = 1
        for (line in normalized.split("\n")) {
            val match = MARKER.matchEntire(line) ?: continue
            val number = match.groupValues[1].toIntOrNull() ?: return false
            if (number != expected) return false
            expected++
        }
        return expected > 1
    }

    fun decodeEntities(input: String): String {
        var current = input
        repeat(MAX_ENTITY_DECODE_PASSES) {
            val decoded = ENTITY.replace(current) { match ->
                val token = match.value
                when {
                    token.startsWith("&#x", ignoreCase = true) -> {
                        decodeNumericEntity(token.substring(3, token.length - 1), 16) ?: token
                    }

                    token.startsWith("&#") -> {
                        decodeNumericEntity(token.substring(2, token.length - 1), 10) ?: token
                    }

                    token == "&apos;" -> "'"
                    else -> StringEscapeUtils.unescapeHtml4(token)
                }
            }
            if (decoded == current) return current
            current = decoded
        }
        return current
    }

    fun normalizeTitle(rawTitle: String): String? {
        var title = decodeEntities(rawTitle)
        if (hasForbiddenTitleChar(title)) return null
        title = trimUnicodeWhitespace(title)
        val label = CHAPTER_LABEL.find(title)
            ?: SPECIAL_LABEL.find(title)
            ?: NUMERIC_LABEL.find(title)
        if (label != null) {
            val prefix = label.value.trimEnd('.', '．', '、')
            val tail = title.substring(label.range.last + 1)
            if (tail != "上" && tail != "中" && tail != "下") {
                val name = SEPARATOR.replaceFirst(tail, "")
                title = if (name.isNotEmpty()) "$prefix $name" else prefix
            }
        }
        if (title.isEmpty() || MARKER.matches(title)) return null
        return title
    }

    fun normalize(
        bytes: ByteArray,
        fallbackCharsetDetector: (ByteArray) -> String = { "UTF-8" },
    ): NormalizeResult {
        if (bytes.isEmpty()) {
            return NormalizeResult.Skipped("empty file")
        }
        val decoded = decodeStrict(bytes, fallbackCharsetDetector)
            ?: return NormalizeResult.Skipped("unsupported or malformed text encoding")

        val lines = splitBookLines(decoded.text).toMutableList()
        val existingMarkers = ArrayList<Pair<Int, Int>>()
        lines.forEachIndexed { index, line ->
            val match = MARKER.matchEntire(line)
            if (match != null) {
                val number = match.groupValues[1].toIntOrNull() ?: -1
                existingMarkers.add(index to number)
            }
        }
        if (existingMarkers.isNotEmpty()) {
            val sequential = existingMarkers.indices.all { existingMarkers[it].second == it + 1 }
            return if (sequential) {
                NormalizeResult.AlreadyUnified(existingMarkers.size)
            } else {
                NormalizeResult.Skipped("non-sequential existing unified markers")
            }
        }

        val rawCandidates = ArrayList<CandidateLine>()
        var primaryCount = 0
        var numericCount = 0
        lines.forEachIndexed { index, line ->
            val kind = classifyCandidateLine(line) ?: return@forEachIndexed
            val title = normalizeTitle(line) ?: return@forEachIndexed
            if (kind == CandidateKind.PRIMARY) primaryCount++
            if (kind == CandidateKind.NUMERIC) numericCount++
            rawCandidates.add(CandidateLine(index, kind, title))
        }

        val dropNumeric = primaryCount >= 1 && (numericCount < 3 || primaryCount * 2 >= numericCount)
        val selected = if (dropNumeric) {
            rawCandidates.filter { it.kind != CandidateKind.NUMERIC }
        } else {
            rawCandidates
        }

        if (selected.isEmpty()) {
            return NormalizeResult.Skipped("no chapter headings detected")
        }
        if (selected.size > MAX_HEADINGS) {
            return NormalizeResult.Skipped("heading count ${selected.size} exceeds $MAX_HEADINGS")
        }

        selected.forEachIndexed { index, candidate ->
            val number = (index + 1).toString().padStart(4, '0')
            lines[candidate.lineIndex] = "第${number}章　${candidate.normalizedTitle}"
        }

        val selectedIndices = selected.mapTo(HashSet(selected.size)) { it.lineIndex }
        lines.forEachIndexed { index, line ->
            if (index !in selectedIndices && MARKER.matches(line)) {
                return NormalizeResult.Skipped("body line collides with unified marker")
            }
        }

        return NormalizeResult.Normalized(
            lines = lines,
            headingCount = selected.size,
            sourceCharset = decoded.charsetName,
        )
    }

    private fun classifyCandidateLine(line: String): CandidateKind? {
        if (hasForbiddenTitleChar(line)) return null
        val decoded = decodeEntities(line)
        if (hasForbiddenTitleChar(decoded)) return null
        val trimmed = trimUnicodeWhitespace(decoded)
        if (trimmed.isEmpty()) return null
        val nfkc = Normalizer.normalize(trimmed, Normalizer.Form.NFKC)

        if (CANDIDATE.matches(nfkc)) {
            if (PROSE_PART_GUARD.containsMatchIn(nfkc)) return null
            if (BARE_SECTION_PROSE_GUARD.containsMatchIn(nfkc)) return null
            val label = LEADING_PRIMARY_LABEL.find(nfkc) ?: return null
            val titleBody = SEPARATOR.replaceFirst(nfkc.substring(label.range.last + 1), "")
            if (isProseTitleBody(titleBody)) return null
            return CandidateKind.PRIMARY
        }
        if (nfkc.length <= 95) {
            val specialMatch = SPECIAL_LABEL.find(nfkc)
            if (specialMatch != null) {
                val titleBody = SEPARATOR.replaceFirst(nfkc.substring(specialMatch.range.last + 1), "")
                if (isProseTitleBody(titleBody)) return null
                return CandidateKind.SPECIAL
            }
            val numericMatch = NUMERIC_LABEL.find(nfkc)
            if (numericMatch != null) {
                val titleBody = SEPARATOR.replaceFirst(nfkc.substring(numericMatch.range.last + 1), "")
                if (isProseTitleBody(titleBody)) return null
                return CandidateKind.NUMERIC
            }
        }
        return null
    }

    private fun isProseTitleBody(titleBody: String): Boolean {
        if (titleBody.isEmpty()) return false
        if (titleBody.endsWith(',') || titleBody.endsWith(';') || titleBody.endsWith('。')) {
            return true
        }
        if (PROSE_QUOTE_END_GUARD.containsMatchIn(titleBody)) return true
        if (MULTI_SENTENCE_GUARD.containsMatchIn(titleBody)) return true
        if (PROSE_DIALOGUE_GUARD.containsMatchIn(titleBody)) return true
        val clauseBreaks = titleBody.count { it == ',' || it == ';' }
        if (clauseBreaks >= 3 ||
            (clauseBreaks >= 2 && titleBody.length > 25) ||
            (clauseBreaks >= 1 && titleBody.length > 35)
        ) {
            return true
        }
        return false
    }

    private fun splitBookLines(text: String): List<String> {
        return text.removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .split("\n")
    }

    private fun decodeStrict(
        bytes: ByteArray,
        fallbackCharsetDetector: (ByteArray) -> String,
    ): DecodedText? {
        if (bytes.startsWithBytes(UTF8_BOM)) {
            val text = decodeWithCharset(bytes, 3, StandardCharsets.UTF_8) ?: return null
            return DecodedText(text, "UTF-8")
        }
        if (bytes.startsWithBytes(UTF16_LE_BOM)) {
            val text = decodeWithCharset(bytes, 2, StandardCharsets.UTF_16LE) ?: return null
            return DecodedText(text, "UTF-16LE")
        }
        if (bytes.startsWithBytes(UTF16_BE_BOM)) {
            val text = decodeWithCharset(bytes, 2, StandardCharsets.UTF_16BE) ?: return null
            return DecodedText(text, "UTF-16BE")
        }

        decodeWithCharset(bytes, 0, StandardCharsets.UTF_8)?.let {
            return DecodedText(it, "UTF-8")
        }

        val sample = if (bytes.size > DETECT_SAMPLE_BYTES) {
            bytes.copyOf(DETECT_SAMPLE_BYTES)
        } else {
            bytes
        }
        val detectedName = runCatching { fallbackCharsetDetector(sample) }.getOrNull()
        val candidateNames = linkedSetOf<String>()
        if (!detectedName.isNullOrBlank()) {
            val normalizedName = when (detectedName.uppercase()) {
                "GB2312", "GBK" -> "GB18030"
                else -> detectedName
            }
            candidateNames.add(normalizedName)
        }
        candidateNames.add("GB18030")
        candidateNames.add("Big5")

        for (charsetName in candidateNames) {
            val charset = runCatching { Charset.forName(charsetName) }.getOrNull() ?: continue
            val text = decodeWithCharset(bytes, 0, charset)
            if (text != null) {
                return DecodedText(text, charset.name())
            }
        }
        return null
    }

    private fun decodeWithCharset(bytes: ByteArray, offset: Int, charset: Charset): String? {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    private fun decodeNumericEntity(digits: String, radix: Int): String? {
        val codePoint = digits.toIntOrNull(radix) ?: return null
        if (codePoint <= 0 || !Character.isValidCodePoint(codePoint)) return null
        if (codePoint in Character.MIN_SURROGATE.code..Character.MAX_SURROGATE.code) return null
        return String(Character.toChars(codePoint))
    }

    private fun hasForbiddenTitleChar(text: String): Boolean {
        if (LINE_BREAK.containsMatchIn(text)) return true
        for (ch in text) {
            if (Character.getType(ch) == Character.CONTROL.toInt() && ch != '\t') {
                return true
            }
        }
        return false
    }

    private fun trimUnicodeWhitespace(text: String): String {
        var start = 0
        var end = text.length
        while (start < end && isUnicodeWhitespace(text[start])) {
            start++
        }
        while (end > start && isUnicodeWhitespace(text[end - 1])) {
            end--
        }
        return if (start == 0 && end == text.length) text else text.substring(start, end)
    }

    private fun isUnicodeWhitespace(ch: Char): Boolean {
        return Character.isWhitespace(ch) ||
            Character.isSpaceChar(ch) ||
            ch == '\uFEFF'
    }

    private fun ByteArray.startsWithBytes(prefix: ByteArray): Boolean {
        if (size < prefix.size) return false
        for (i in prefix.indices) {
            if (this[i] != prefix[i]) return false
        }
        return true
    }
}
