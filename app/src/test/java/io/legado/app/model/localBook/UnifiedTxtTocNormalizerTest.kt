package io.legado.app.model.localBook

import io.legado.app.data.entities.TxtTocRule
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class UnifiedTxtTocNormalizerTest {

    @Test
    fun `normalizes standard chapters volumes special parts entities and spacing`() {
        val raw = listOf(
            "书名简介",
            "",
            "  序章：风起之前  ",
            "序章正文。",
            "序章的秘密不能算章节。",
            "第一卷　初入江湖",
            "第一章：&lt;初遇&gt;&amp;&#x4E16;&#30028;",
            "正文第一段。",
            "1. 列表项一不该分章",
            "2. 列表项二不该分章",
            "第一节课开始了。",
            "第一部分先讲规则。",
            "一节车厢里坐满了人。",
            "第一章开始了。他走出了门。",
            "第2章上",
            "上篇正文。",
            "正文卷 第 3-4 章&nbsp;—合章风雨",
            "合章正文。",
            "【第5章】　括号保留",
            "括号章正文。",
            "番外一（婚礼）",
            "番外正文。",
            "后记",
            "完结感言。",
            "",
        ).joinToString("\r\n")

        val result = UnifiedTxtTocNormalizer.normalize(raw.toByteArray(StandardCharsets.UTF_8))
        assertTrue(result is UnifiedTxtTocNormalizer.NormalizeResult.Normalized)
        val normalized = result as UnifiedTxtTocNormalizer.NormalizeResult.Normalized
        assertEquals(8, normalized.headingCount)

        val outputBytes = normalized.toUtf8BomLfBytes()
        assertArrayEquals(
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()),
            outputBytes.copyOfRange(0, 3),
        )
        val outputText = String(outputBytes, 3, outputBytes.size - 3, StandardCharsets.UTF_8)
        assertFalse("Output must use LF only", outputText.contains("\r"))
        assertTrue("Trailing newline should be preserved", outputText.endsWith("\n"))

        val lines = outputText.split("\n")
        val headings = lines.filter { it.startsWith("第") && it.contains("章　") }
        assertEquals(
            listOf(
                "第0001章　序章 风起之前",
                "第0002章　第一卷 初入江湖",
                "第0003章　第一章 <初遇>&世界",
                "第0004章　第2章上",
                "第0005章　正文卷 第 3-4 章 合章风雨",
                "第0006章　【第5章】　括号保留",
                "第0007章　番外一 （婚礼）",
                "第0008章　后记",
            ),
            headings,
        )
        assertTrue(lines.contains("1. 列表项一不该分章"))
        assertTrue(lines.contains("第一节课开始了。"))
        assertTrue(lines.contains("一节车厢里坐满了人。"))
    }

    @Test
    fun `normalizes numeric chapter books when no standard chapter headings exist`() {
        val raw = listOf(
            "序言　开篇",
            "开篇内容。",
            "1. 初见",
            "第一章内容。",
            "2、重逢",
            "第二章内容。",
            "３．终局",
            "第三章内容。",
        ).joinToString("\n")

        val result = UnifiedTxtTocNormalizer.normalize(raw.toByteArray(StandardCharsets.UTF_8))
        val normalized = result as UnifiedTxtTocNormalizer.NormalizeResult.Normalized
        assertEquals(4, normalized.headingCount)
        assertEquals("第0001章　序言 开篇", normalized.lines[0])
        assertEquals("第0002章　1 初见", normalized.lines[2])
        assertEquals("第0003章　2 重逢", normalized.lines[4])
        assertEquals("第0004章　３ 终局", normalized.lines[6])
    }

    @Test
    fun `converts gb18030 crlf book to utf8 bom lf losslessly`() {
        val raw = "第一章：山雨欲来\r\n正文包含中文与全角标点。\r\n第二章：风满楼\r\n第二章正文。"
        val gbBytes = raw.toByteArray(Charset.forName("GB18030"))

        val result = UnifiedTxtTocNormalizer.normalize(gbBytes) { "GBK" }
        val normalized = result as UnifiedTxtTocNormalizer.NormalizeResult.Normalized
        assertEquals("GB18030", normalized.sourceCharset)
        assertEquals(2, normalized.headingCount)

        val outputBytes = normalized.toUtf8BomLfBytes()
        val outputText = String(outputBytes, 3, outputBytes.size - 3, StandardCharsets.UTF_8)
        assertEquals(
            "第0001章　第一章 山雨欲来\n正文包含中文与全角标点。\n第0002章　第二章 风满楼\n第二章正文。",
            outputText,
        )
    }

    @Test
    fun `detects already unified books and skips rewriting`() {
        val unified = "\uFEFF第0001章　第一章 开头\n正文一。\n第0002章　第二章 结尾\n正文二。\n"

        val result = UnifiedTxtTocNormalizer.normalize(unified.toByteArray(StandardCharsets.UTF_8))
        assertEquals(
            UnifiedTxtTocNormalizer.NormalizeResult.AlreadyUnified(2),
            result,
        )
    }

    @Test
    fun `skips non sequential existing unified markers or books without headings`() {
        val brokenMarkers = "第0002章　第二章\n正文。\n第0003章　第三章\n正文。"
        assertTrue(
            UnifiedTxtTocNormalizer.normalize(brokenMarkers.toByteArray())
                is UnifiedTxtTocNormalizer.NormalizeResult.Skipped
        )

        val plainText = "这是一段没有章节标题的纯文本。\n第二行内容。"
        assertTrue(
            UnifiedTxtTocNormalizer.normalize(plainText.toByteArray())
                is UnifiedTxtTocNormalizer.NormalizeResult.Skipped
        )
    }

    @Test
    fun `skips malformed bytes instead of corrupting text`() {
        val invalidBytes = byteArrayOf(0x80.toByte(), 0xFF.toByte(), 0xFE.toByte(), 0x81.toByte())
        val result = UnifiedTxtTocNormalizer.normalize(invalidBytes) { "UTF-8" }
        assertTrue(result is UnifiedTxtTocNormalizer.NormalizeResult.Skipped)
    }

    @Test
    fun `selects enabled unified rule for single chapter and volume header books`() {
        val unifiedRule = UnifiedTxtTocNormalizer.defaultUnifiedTocRule()
        val otherRule = TxtTocRule(id = -1, name = "目录", rule = "^第.*章", enable = true)

        val singleChapter = "\uFEFF第0001章　序章 短文\n只有短短一行。"
        assertSame(
            unifiedRule,
            UnifiedTxtTocNormalizer.selectUnifiedTocRule(singleChapter, listOf(otherRule, unifiedRule)),
        )

        val volumeThenChapter = "第0001章　第一卷 缘起\n第0002章　第一章 初遇\n正文。"
        assertSame(
            unifiedRule,
            UnifiedTxtTocNormalizer.selectUnifiedTocRule(volumeThenChapter, listOf(unifiedRule, otherRule)),
        )

        val disabledRules = listOf(otherRule)
        assertNull(UnifiedTxtTocNormalizer.selectUnifiedTocRule(singleChapter, disabledRules))

        val ordinaryBook = "第一章 初遇\n正文。"
        assertNull(UnifiedTxtTocNormalizer.selectUnifiedTocRule(ordinaryBook, listOf(unifiedRule, otherRule)))
    }

    @Test
    fun `accepts period separator after chapter label while rejecting prose sentences`() {
        val raw = listOf(
            "序章。 风起之前",
            "序章正文。",
            "第1章。  宛城之殇",
            "第一章开始了。他走出了门。",
            "第一章开始了。他走出了门",
            "第一章开始了，",
            "第一章结束了。”",
            "第5章  。救命恩人",
            "正文。",
            "第16章。回到学校",
            "    第一节结束的课间，柳若梅扶着墙壁走进教室，看起来脚伤好了大半，我正犹豫着要不要上前搀扶，宋芸姗就闪现到我跟前，露出无辜的眼神说道：“赵海，你的古文很厉害，有没有什么学习方法？教教我呗！”",
            "第一章说到这里，她微微一笑，轻声说道：“明天见！”",
            "第34章《江城子·霍骠姚》",
            "第35章：“开始”",
            "第36章 风起，云涌",
            "第37章。",
        ).joinToString("\n")

        val result = UnifiedTxtTocNormalizer.normalize(raw.toByteArray(StandardCharsets.UTF_8))
        assertTrue(result is UnifiedTxtTocNormalizer.NormalizeResult.Normalized)
        val normalized = result as UnifiedTxtTocNormalizer.NormalizeResult.Normalized
        val headings = normalized.lines.filter { it.startsWith("第") && it.contains("章　") }
        assertEquals(
            listOf(
                "第0001章　序章 风起之前",
                "第0002章　第1章 宛城之殇",
                "第0003章　第5章 救命恩人",
                "第0004章　第16章 回到学校",
                "第0005章　第34章 《江城子·霍骠姚》",
                "第0006章　第35章 “开始”",
                "第0007章　第36章 风起，云涌",
                "第0008章　第37章",
            ),
            headings,
        )
        assertTrue(normalized.lines.contains("第一章开始了。他走出了门。"))
        assertTrue(normalized.lines.contains("第一章开始了。他走出了门"))
        assertTrue(normalized.lines.contains("第一章开始了，"))
        assertTrue(normalized.lines.contains("第一章结束了。”"))
        assertTrue(normalized.lines.any { it.contains("第一节结束的课间") && !it.startsWith("第0") })
        assertTrue(normalized.lines.contains("第一章说到这里，她微微一笑，轻声说道：“明天见！”"))
    }

    @Test
    fun `built in default txt toc rules include unified txt rule`() {
        val ruleJson = readProjectFile("src/main/assets/defaultData/txtTocRule.json")
        assertTrue(ruleJson.contains("\"name\": \"统一 TXT 目录\""))
        assertTrue(ruleJson.contains("\"serialNumber\": -1000"))
        assertTrue(ruleJson.contains("第[0-9]{4}章　"))
        assertTrue(ruleJson.contains("replace(/^第[0-9]{4}章　/, \\\"\\\").trim()"))
    }

    private fun readProjectFile(relativePath: String): String {
        val candidates = listOf(
            File(relativePath),
            File("app", relativePath),
        )
        return candidates.first(File::isFile).readText()
    }
}
