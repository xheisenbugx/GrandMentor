package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.gm

/**
 * The web's `mdLite` (ui.js) plus the few tags our own translations carry (`tHtml`: `<strong>`,
 * `<em>`, `<br>`), as Compose text. Lesson, classic and feedback copy only uses this subset:
 * paragraphs (blank line), `**bold**`, `*italic*`, `` `code` ``, line breaks. Anything else is
 * shown literally, so content can never inject markup.
 */
object Md {
    private val PARA = Regex("\\n{2,}|</p>\\s*<p>|<p>|</p>")
    private val INLINE = Regex(
        """\*\*(.+?)\*\*|<strong>(.+?)</strong>|<b>(.+?)</b>|(?<!\*)\*(?!\s)(.+?)\*(?!\*)|<em>(.+?)</em>|<i>(.+?)</i>|`([^`]+)`|<br\s*/?>|\n""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /** Paragraphs of [text], each an [AnnotatedString]. */
    fun parse(text: String, codeBg: Color = Color(0x22888888)): List<AnnotatedString> =
        text.split(PARA).map { it.trim('\n') }.filter { it.isNotBlank() }.map { para ->
            buildAnnotatedString { inline(para, codeBg) }
        }

    private fun AnnotatedString.Builder.inline(s: String, codeBg: Color) {
        var at = 0
        for (m in INLINE.findAll(s)) {
            if (m.range.first > at) append(s.substring(at, m.range.first))
            val g = m.groupValues
            when {
                g[1].isNotEmpty() || g[2].isNotEmpty() || g[3].isNotEmpty() ->
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inline(g[1] + g[2] + g[3], codeBg) }
                g[4].isNotEmpty() || g[5].isNotEmpty() || g[6].isNotEmpty() ->
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { inline(g[4] + g[5] + g[6], codeBg) }
                g[7].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(g[7]) }
                else -> append('\n')
            }
            at = m.range.last + 1
        }
        if (at < s.length) append(s.substring(at))
    }

    /** Plain text without markup (TalkBack, tests). */
    fun plain(text: String): String = parse(text).joinToString("\n\n") { it.text }
}

/** A `.md` block: paragraphs spaced like the web's `<p>` margins. */
@Composable
fun MdText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = gm.text,
    fontSize: TextUnit = FontSize.md,
    fontWeight: FontWeight? = null,
    lineHeight: TextUnit = (fontSize.value * 1.5f).sp,
) {
    val c = gm
    val paras = remember(text, c.isDark) { Md.parse(text, c.surface3) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (p in paras) Text(p, color = color, fontSize = fontSize, fontWeight = fontWeight, lineHeight = lineHeight)
    }
}
