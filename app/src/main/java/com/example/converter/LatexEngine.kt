package com.example.converter

data class ParsedLatexDocument(
    val title: String,
    val author: String,
    val blocks: List<DocxBlock>,
    val renderedPlainText: String
)

/**
 * Lightweight TeXmaker / LaTeX parser & renderer supporting sections, titles, authors,
 * inline formatting (\textbf, \textit, \emph, \texttt), lists (itemize/enumerate),
 * equations/math symbols (\frac, \sum, \int, \sqrt, Greek letters), and tables.
 */
object LatexEngine {

    private val greekAndMathMap = mapOf(
        "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ",
        "\\epsilon" to "ε", "\\theta" to "θ", "\\lambda" to "λ", "\\mu" to "μ",
        "\\pi" to "π", "\\sigma" to "σ", "\\phi" to "φ", "\\omega" to "ω",
        "\\Delta" to "Δ", "\\Sigma" to "Σ", "\\Omega" to "Ω", "\\Pi" to "Π",
        "\\sum" to "∑", "\\prod" to "∏", "\\int" to "∫", "\\infty" to "∞",
        "\\pm" to "±", "\\times" to "×", "\\div" to "÷", "\\leq" to "≤",
        "\\geq" to "≥", "\\neq" to "≠", "\\approx" to "≈", "\\rightarrow" to "→",
        "\\leftarrow" to "←", "\\Rightarrow" to "⇒", "\\forall" to "∀",
        "\\exists" to "∃", "\\in" to "∈", "\\cdot" to "·"
    )

    fun parse(rawTex: String, fallbackTitle: String = "LaTeX Document"): ParsedLatexDocument {
        val cleaned = stripComments(rawTex)
        val title = extractCommandArg(cleaned, "title")?.let { renderInlineMathAndText(it) } ?: fallbackTitle
        val author = extractCommandArg(cleaned, "author")?.let { renderInlineMathAndText(it) } ?: ""

        val docBody = cleaned
            .substringAfter("\\begin{document}", cleaned)
            .substringBefore("\\end{document}")

        val blocks = mutableListOf<DocxBlock>()
        if (title.isNotBlank()) {
            blocks.add(DocxBlock.Heading(1, title))
        }
        if (author.isNotBlank()) {
            blocks.add(DocxBlock.Paragraph(listOf(DocxRun("By $author", italic = true))))
        }

        val lines = docBody.lines()
        var inList = false
        var listIndex = 0
        var inOrderedList = false
        var inCodeBlock = false
        val codeBuf = StringBuilder()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isBlank()) continue
            if (line.startsWith("\\maketitle") || line.startsWith("\\tableofcontents")) continue

            if (line.startsWith("\\begin{verbatim}") || line.startsWith("\\begin{lstlisting}")) {
                inCodeBlock = true
                codeBuf.clear()
                continue
            }
            if (line.startsWith("\\end{verbatim}") || line.startsWith("\\end{lstlisting}")) {
                inCodeBlock = false
                if (codeBuf.isNotEmpty()) {
                    blocks.add(DocxBlock.Paragraph(listOf(DocxRun(codeBuf.toString().trimEnd(), isCode = true))))
                }
                continue
            }
            if (inCodeBlock) {
                codeBuf.appendLine(rawLine)
                continue
            }

            when {
                line.startsWith("\\begin{itemize}") -> {
                    inList = true; inOrderedList = false; listIndex = 0
                }
                line.startsWith("\\begin{enumerate}") -> {
                    inList = true; inOrderedList = true; listIndex = 0
                }
                line.startsWith("\\end{itemize}") || line.startsWith("\\end{enumerate}") -> {
                    inList = false; inOrderedList = false; listIndex = 0
                }
                line.startsWith("\\newpage") || line.startsWith("\\clearpage") -> {
                    blocks.add(DocxBlock.PageBreak)
                }
                line.startsWith("\\section") -> {
                    val heading = extractCurlyValue(line.removePrefix("\\section*").removePrefix("\\section"))
                    if (heading.isNotBlank()) blocks.add(DocxBlock.Heading(1, renderInlineMathAndText(heading)))
                }
                line.startsWith("\\subsection") -> {
                    val heading = extractCurlyValue(line.removePrefix("\\subsection*").removePrefix("\\subsection"))
                    if (heading.isNotBlank()) blocks.add(DocxBlock.Heading(2, renderInlineMathAndText(heading)))
                }
                line.startsWith("\\subsubsection") -> {
                    val heading = extractCurlyValue(line.removePrefix("\\subsubsection*").removePrefix("\\subsubsection"))
                    if (heading.isNotBlank()) blocks.add(DocxBlock.Heading(3, renderInlineMathAndText(heading)))
                }
                line.startsWith("\\item") -> {
                    val text = line.removePrefix("\\item").trim()
                    listIndex++
                    val prefix = if (inOrderedList) "$listIndex. " else ""
                    val runs = parseFormattedRuns(prefix + text)
                    blocks.add(DocxBlock.Paragraph(runs, isBullet = !inOrderedList))
                }
                line.startsWith("\\begin{") || line.startsWith("\\end{") || line.startsWith("\\usepackage") || line.startsWith("\\documentclass") -> {
                    // Structural LaTeX command skipped from body output
                }
                else -> {
                    val normalized = line.replace("\\\\", "\n")
                    blocks.add(DocxBlock.Paragraph(parseFormattedRuns(normalized), isBullet = inList && !inOrderedList))
                }
            }
        }

        if (blocks.isEmpty()) {
            blocks.add(DocxBlock.Paragraph(listOf(DocxRun(renderInlineMathAndText(rawTex)))))
        }

        val plain = buildString {
            for (b in blocks) {
                when (b) {
                    is DocxBlock.Heading -> appendLine(b.text).appendLine()
                    is DocxBlock.Paragraph -> {
                        if (b.isBullet) append("• ")
                        appendLine(b.runs.joinToString("") { it.text })
                    }
                    is DocxBlock.Table -> {
                        b.rows.forEach { appendLine(it.joinToString(" | ")) }
                        appendLine()
                    }
                    is DocxBlock.EmbeddedImage -> appendLine("[Image]")
                    DocxBlock.PageBreak -> appendLine("--- Page Break ---")
                }
            }
        }.trim()

        return ParsedLatexDocument(
            title = title,
            author = author,
            blocks = blocks,
            renderedPlainText = plain
        )
    }

    private fun stripComments(tex: String): String {
        return tex.lines().joinToString("\n") { line ->
            val idx = findUnescapedPercent(line)
            if (idx >= 0) line.substring(0, idx) else line
        }
    }

    private fun findUnescapedPercent(line: String): Int {
        for (i in line.indices) {
            if (line[i] == '%' && (i == 0 || line[i - 1] != '\\')) {
                return i
            }
        }
        return -1
    }

    private fun extractCommandArg(source: String, command: String): String? {
        val m = Regex("\\\\$command\\s*\\{([^}]*)\\}").find(source)
        return m?.groupValues?.getOrNull(1)?.trim()
    }

    private fun extractCurlyValue(fragment: String): String {
        val start = fragment.indexOf('{')
        val end = fragment.lastIndexOf('}')
        return if (start >= 0 && end > start) fragment.substring(start + 1, end).trim() else fragment.trim()
    }

    private fun parseFormattedRuns(text: String): List<DocxRun> {
        val runs = mutableListOf<DocxRun>()
        val tokenRegex = Regex("(\\\\textbf\\{[^}]*\\}|\\\\textit\\{[^}]*\\}|\\\\emph\\{[^}]*\\}|\\\\underline\\{[^}]*\\}|\\\\texttt\\{[^}]*\\})")
        var cursor = 0
        for (m in tokenRegex.findAll(text)) {
            if (m.range.first > cursor) {
                val plainChunk = renderInlineMathAndText(text.substring(cursor, m.range.first))
                if (plainChunk.isNotEmpty()) runs.add(DocxRun(plainChunk))
            }
            val token = m.value
            val inner = renderInlineMathAndText(extractCurlyValue(token))
            when {
                token.startsWith("\\textbf") -> runs.add(DocxRun(inner, bold = true))
                token.startsWith("\\textit") || token.startsWith("\\emph") -> runs.add(DocxRun(inner, italic = true))
                token.startsWith("\\underline") -> runs.add(DocxRun(inner, underline = true))
                token.startsWith("\\texttt") -> runs.add(DocxRun(inner, isCode = true))
                else -> runs.add(DocxRun(inner))
            }
            cursor = m.range.last + 1
        }
        if (cursor < text.length) {
            val rest = renderInlineMathAndText(text.substring(cursor))
            if (rest.isNotEmpty()) runs.add(DocxRun(rest))
        }
        return if (runs.isEmpty()) listOf(DocxRun(renderInlineMathAndText(text))) else runs
    }

    fun renderInlineMathAndText(input: String): String {
        var out = input
        out = out.replace(Regex("\\\\frac\\{([^}]*)\\}\\{([^}]*)\\}"), "($1)/($2)")
        out = out.replace(Regex("\\\\sqrt\\{([^}]*)\\}"), "√($1)")
        out = out.replace(Regex("\\^\\{([^}]*)\\}"), "^$1")
        out = out.replace(Regex("_\\{([^}]*)\\}"), "_$1")
        for ((k, v) in greekAndMathMap) {
            out = out.replace(k, v)
        }
        out = out.replace("$$", "")
            .replace("$", "")
            .replace("\\[", "")
            .replace("\\]", "")
            .replace("\\%", "%")
            .replace("\\&", "&")
            .replace("\\_", "_")
            .replace("\\#", "#")
            .replace("~", " ")
        out = out.replace(Regex("\\\\[a-zA-Z]+\\*?"), "")
            .replace("{", "")
            .replace("}", "")
        return out.replace(Regex("[ \\t]{2,}"), " ").trim()
    }
}
