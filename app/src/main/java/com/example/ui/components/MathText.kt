package com.example.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.sp

/**
 * Formats mathematical notation like a human textbook or handwritten notebook:
 * - Converts caret powers (`x^2`, `e^{-x}`, `10^-3`, `m/s^2`) into TRUE raised superscripts
 * - Converts underscore subscripts (`R_1`, `v_0`, `F_{net}`) into TRUE lowered subscripts
 * - Converts LaTeX-ish / ASCII math tokens (`\frac{a}{b}`, `sqrt(...)`, `<=`, `>=`, `!=`, `->`, `=>`, `pi`, `theta`, `delta`, `+-`, `×`)
 *   into crisp Unicode mathematical signs.
 */
object MathText {

    private val superscriptDigits = mapOf(
        '⁰' to "0", '¹' to "1", '²' to "2", '³' to "3", '⁴' to "4",
        '⁵' to "5", '⁶' to "6", '⁷' to "7", '⁸' to "8", '⁹' to "9",
        '⁺' to "+", '⁻' to "−", 'ⁿ' to "n", 'ⁱ' to "i"
    )
    private val subscriptDigits = mapOf(
        '₀' to "0", '₁' to "1", '₂' to "2", '₃' to "3", '₄' to "4",
        '₅' to "5", '₆' to "6", '₇' to "7", '₈' to "8", '₉' to "9",
        '₊' to "+", '₋' to "−"
    )

    fun normalizeMathSymbols(raw: String): String {
        var s = raw
            .replace("$", "")
            .replace("**", "")
            .replace("\\times", "×")
            .replace("\\cdot", "·")
            .replace("\\div", "÷")
            .replace("\\pm", "±")
            .replace("\\neq", "≠")
            .replace("\\leq", "≤")
            .replace("\\geq", "≥")
            .replace("\\approx", "≈")
            .replace("\\rightarrow", "→")
            .replace("\\Rightarrow", "⇒")
            .replace("\\to", "→")
            .replace("\\infty", "∞")
            .replace("\\int", "∫")
            .replace("\\sum", "∑")
            .replace("\\Delta", "Δ")
            .replace("\\delta", "δ")
            .replace("\\theta", "θ")
            .replace("\\alpha", "α")
            .replace("\\beta", "β")
            .replace("\\gamma", "γ")
            .replace("\\lambda", "λ")
            .replace("\\omega", "ω")
            .replace("\\Omega", "Ω")
            .replace("\\mu", "μ")
            .replace("\\sigma", "σ")
            .replace("\\tau", "τ")
            .replace("\\rho", "ρ")
            .replace("\\eta", "η")
            .replace("\\pi", "π")
            .replace("\\degree", "°")
            .replace("\\circ", "°")
            .replace("!=", "≠")
            .replace("<=", "≤")
            .replace(">=", "≥")
            .replace("+-", "±")
            .replace("=>", "⇒")
            .replace("->", "→")

        // Convert \frac{a}{b} → a⁄b (or (a)/(b) if longer)
        s = Regex("""\\frac\{([^}]+)\}\{([^}]+)\}""").replace(s) { m ->
            val num = m.groupValues[1].trim()
            val den = m.groupValues[2].trim()
            when ("$num/$den") {
                "1/2" -> "½"
                "1/4" -> "¼"
                "3/4" -> "¾"
                "1/3" -> "⅓"
                "2/3" -> "⅔"
                else -> if (num.length <= 4 && den.length <= 4) "$num⁄$den" else "($num)/($den)"
            }
        }

        // Convert \sqrt{...} and sqrt(...)
        s = Regex("""\\sqrt\{([^}]+)\}""").replace(s) { m -> "√(${m.groupValues[1].trim()})" }
        s = Regex("""\bsqrt\(([^)]+)\)""").replace(s) { m -> "√(${m.groupValues[1].trim()})" }

        // Clean common ASCII word operators gently
        s = Regex("""(?<=[0-9a-zA-Z)\]])\s*\*\s*(?=[0-9a-zA-Z(\[√])""").replace(s) { " × " }
        s = Regex("""(?<=\d)\s*deg\b""").replace(s) { "°" }

        return s
    }

    /**
     * Converts raw math text into a Jetpack Compose [AnnotatedString] with real
     * raised superscripts and lowered subscripts (matching how a person writes powers).
     */
    fun formatAnnotated(raw: String, baseSizeSp: Float = 15f): AnnotatedString {
        val cleaned = normalizeMathSymbols(raw)
        val supStyle = SpanStyle(
            baselineShift = BaselineShift.Superscript,
            fontSize = (baseSizeSp * 0.72f).sp
        )
        val subStyle = SpanStyle(
            baselineShift = BaselineShift.Subscript,
            fontSize = (baseSizeSp * 0.72f).sp
        )
        return buildAnnotatedString {
            var i = 0
            while (i < cleaned.length) {
                val ch = cleaned[i]
                when {
                    // Already-Unicode superscript chars → render uniformly raised & sized
                    ch in superscriptDigits -> {
                        val mapped = superscriptDigits[ch]!!
                        pushStyle(supStyle)
                        append(mapped)
                        pop()
                        i++
                    }
                    // Already-Unicode subscript chars → render uniformly lowered & sized
                    ch in subscriptDigits -> {
                        val mapped = subscriptDigits[ch]!!
                        pushStyle(subStyle)
                        append(mapped)
                        pop()
                        i++
                    }
                    // Caret exponent: x^{2n+1} or x^2 or e^-x
                    ch == '^' && i + 1 < cleaned.length -> {
                        val (expr, nextIdx) = readScriptToken(cleaned, i + 1)
                        if (expr.isNotEmpty()) {
                            pushStyle(supStyle)
                            append(expr.replace("-", "−"))
                            pop()
                            i = nextIdx
                        } else {
                            append(ch)
                            i++
                        }
                    }
                    // Underscore subscript: R_{eq} or v_0 or R_1
                    ch == '_' && i + 1 < cleaned.length -> {
                        val (expr, nextIdx) = readScriptToken(cleaned, i + 1)
                        if (expr.isNotEmpty()) {
                            pushStyle(subStyle)
                            append(expr)
                            pop()
                            i = nextIdx
                        } else {
                            append(ch)
                            i++
                        }
                    }
                    // Subtle italic math feel for single-letter derivative 'd' only inside dy/dx is skipped; keep crisp legibility
                    else -> {
                        append(ch)
                        i++
                    }
                }
            }
        }
    }

    /**
     * Reads `{...}`, `(...)`, or a compact token like `-3`, `2n`, `0`, `x` after `^` or `_`.
     */
    private fun readScriptToken(text: String, start: Int): Pair<String, Int> {
        if (start >= text.length) return "" to start
        return when (text[start]) {
            '{' -> {
                val end = text.indexOf('}', start + 1)
                if (end > start) text.substring(start + 1, end) to (end + 1)
                else "" to start
            }
            '(' -> {
                val end = text.indexOf(')', start + 1)
                if (end > start && end - start <= 12) text.substring(start + 1, end) to (end + 1)
                else "" to start
            }
            else -> {
                var end = start
                if (text[end] == '-' || text[end] == '+') end++
                while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '.')) {
                    end++
                }
                if (end == start) "" to start else text.substring(start, end) to end
            }
        }
    }

    /** Plain Unicode version for Android Canvas native drawText labels. */
    fun formatPlainForCanvas(raw: String): String {
        val supMap = mapOf(
            '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
            '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '⁹' to '⁹',
            '-' to '⁻', '+' to '⁺', 'n' to 'ⁿ'
        )
        val subMap = mapOf(
            '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
            '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉'
        )
        var s = normalizeMathSymbols(raw)
        s = Regex("""\^\{?([0-9n+\-]{1,4})\}?""").replace(s) { m ->
            m.groupValues[1].map { supMap[it] ?: it }.joinToString("")
        }
        s = Regex("""_\{?([0-9]{1,3})\}?""").replace(s) { m ->
            m.groupValues[1].map { subMap[it] ?: it }.joinToString("")
        }
        return s
    }
}
