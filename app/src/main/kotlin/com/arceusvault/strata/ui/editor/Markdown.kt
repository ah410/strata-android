package com.arceusvault.strata.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.arceusvault.strata.ui.theme.PlexMono
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser

/**
 * Renders Markdown to styled text for the editor's preview. Raw HTML is shown as text and
 * links are not clickable: a file on the NAS shouldn't be able to send you anywhere.
 */
object Markdown {
    private val parser = Parser.builder().build()

    fun render(source: String, ink: Color, dim: Color, accent: Color, codeBg: Color): AnnotatedString {
        val doc = parser.parse(source)
        return buildAnnotatedString {
            doc.accept(object : AbstractVisitor() {
                // The last two characters written; avoids re-reading the whole builder.
                private var tail = ""

                private fun put(s: String) {
                    if (s.isEmpty()) return
                    append(s)
                    tail = (tail + s).takeLast(2)
                }

                private var listDepth = 0
                private var ordered = mutableListOf<Int?>()

                private fun block(after: () -> Unit) {
                    if (length > 0 && !tail.endsWith("\n\n")) put(if (tail.endsWith("\n")) "\n" else "\n\n")
                    after()
                }

                override fun visit(heading: Heading) = block {
                    val size = when (heading.level) { 1 -> 24.sp; 2 -> 20.sp; 3 -> 17.sp; else -> 15.sp }
                    withStyle(SpanStyle(fontSize = size, fontWeight = FontWeight.SemiBold, color = ink)) { visitChildren(heading) }
                }

                override fun visit(paragraph: Paragraph) {
                    if (listDepth > 0) visitChildren(paragraph) else block { visitChildren(paragraph) }
                }

                override fun visit(text: Text) { put(text.literal) }
                override fun visit(softLineBreak: SoftLineBreak) { put(" ") }
                override fun visit(hardLineBreak: HardLineBreak) { put("\n") }

                override fun visit(emphasis: Emphasis) =
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { visitChildren(emphasis) }

                override fun visit(strongEmphasis: StrongEmphasis) =
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { visitChildren(strongEmphasis) }

                override fun visit(code: Code) =
                    withStyle(SpanStyle(fontFamily = PlexMono, background = codeBg)) { put(code.literal) }

                override fun visit(fencedCodeBlock: FencedCodeBlock) = block {
                    withStyle(SpanStyle(fontFamily = PlexMono, background = codeBg, fontSize = 13.sp)) { put(fencedCodeBlock.literal.trimEnd()) }
                }

                override fun visit(indentedCodeBlock: IndentedCodeBlock) = block {
                    withStyle(SpanStyle(fontFamily = PlexMono, background = codeBg, fontSize = 13.sp)) { put(indentedCodeBlock.literal.trimEnd()) }
                }

                override fun visit(link: Link) = withStyle(SpanStyle(color = accent)) { visitChildren(link) }

                override fun visit(blockQuote: BlockQuote) = block {
                    withStyle(SpanStyle(color = dim, fontStyle = FontStyle.Italic)) { put("▎ "); visitChildren(blockQuote) }
                }

                override fun visit(bulletList: BulletList) = list(null) { visitChildren(bulletList) }
                override fun visit(orderedList: OrderedList) = list(orderedList.markerStartNumber ?: 1) { visitChildren(orderedList) }

                private fun list(start: Int?, body: () -> Unit) {
                    if (listDepth == 0) block {} else put("\n")
                    listDepth++
                    ordered.add(start)
                    body()
                    ordered.removeAt(ordered.lastIndex)
                    listDepth--
                }

                override fun visit(listItem: ListItem) {
                    if (!tail.endsWith("\n") && length > 0) put("\n")
                    put("    ".repeat(listDepth - 1))
                    val n = ordered.lastOrNull()
                    if (n != null) { put("$n. "); ordered[ordered.lastIndex] = n + 1 } else put("•  ")
                    visitChildren(listItem)
                }

                override fun visit(thematicBreak: ThematicBreak) = block { withStyle(SpanStyle(color = dim)) { put("────────") } }

                // HTML is untrusted content: show it as text, never interpret it.
                override fun visit(htmlBlock: HtmlBlock) = block { withStyle(SpanStyle(fontFamily = PlexMono, color = dim)) { put(htmlBlock.literal) } }
                override fun visit(htmlInline: HtmlInline) { withStyle(SpanStyle(fontFamily = PlexMono, color = dim)) { put(htmlInline.literal) } }
            })
        }
    }
}
