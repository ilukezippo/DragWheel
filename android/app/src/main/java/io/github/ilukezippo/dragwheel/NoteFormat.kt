package io.github.ilukezippo.dragwheel

import android.graphics.Typeface
import android.text.Editable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import org.json.JSONArray

/**
 * A sticky note's formatting, as in Word:
 *  - lines can be a checklist (☐ / ☑), a choice (○ / ◉), bullets (•) or numbered (1. 2. 3.) — kept as plain
 *    characters at the start of the line, so the note reads fine anywhere (and on Windows);
 *  - bold, italic, underline, strikethrough and text size on any part — kept beside the text as a list of
 *    ranges: [start, end, "b" | "i" | "u" | "s" | "z", size].
 */
object NoteFormat {
    const val BOX = "☐ "
    const val BOXED = "☑ "
    const val RADIO = "○ "
    const val RADIOED = "◉ "
    const val BULLET = "• "
    private val NUM = Regex("^(\\d{1,3})\\. ")

    enum class Kind { CHECK, RADIO, BULLET, NUMBER }

    /** The list marker a line starts with ("☐ ", "1. "…), or null. */
    fun prefix(line: CharSequence): String? {
        val s = line.toString()
        return when {
            s.startsWith(BOX) -> BOX
            s.startsWith(BOXED) -> BOXED
            s.startsWith(RADIO) -> RADIO
            s.startsWith(RADIOED) -> RADIOED
            s.startsWith(BULLET) -> BULLET
            else -> NUM.find(s)?.value
        }
    }

    fun kind(prefix: String?): Kind? = when (prefix) {
        null -> null
        BOX, BOXED -> Kind.CHECK
        RADIO, RADIOED -> Kind.RADIO
        BULLET -> Kind.BULLET
        else -> Kind.NUMBER
    }

    private fun lineStart(t: CharSequence, at: Int): Int {
        var i = at.coerceIn(0, t.length)
        while (i > 0 && t[i - 1] != '\n') i--
        return i
    }

    private fun lineEnd(t: CharSequence, at: Int): Int {
        var i = at.coerceIn(0, t.length)
        while (i < t.length && t[i] != '\n') i++
        return i
    }

    private fun line(t: CharSequence, start: Int) = t.subSequence(start, lineEnd(t, start))

    /** The starts of the lines from [a] to [b]. */
    private fun lineStarts(t: CharSequence, a: Int, b: Int): List<Int> {
        val out = mutableListOf(lineStart(t, a))
        var i = out[0]
        val end = maxOf(a, b)
        while (true) {
            val e = lineEnd(t, i)
            if (e >= end || e >= t.length) break
            i = e + 1
            out += i
        }
        return out
    }

    private fun numberBefore(t: CharSequence, start: Int): Int {
        if (start == 0) return 0
        val prev = lineStart(t, start - 1)
        return NUM.find(line(t, prev))?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private fun fresh(k: Kind, n: Int) = when (k) {
        Kind.CHECK -> BOX
        Kind.RADIO -> RADIO
        Kind.BULLET -> BULLET
        Kind.NUMBER -> "$n. "
    }

    /** The list button: the selected lines become (or stop being) a checklist / choices / bullets / numbered. */
    fun toggleList(e: Editable, a: Int, b: Int, k: Kind) {
        val starts = lineStarts(e, a, b)
        val all = starts.all { kind(prefix(line(e, it))) == k }
        var n = numberBefore(e, starts.first())
        val plan = starts.map { s ->
            val old = prefix(line(e, s))
            Triple(s, old?.length ?: 0, if (all) "" else fresh(k, ++n))
        }
        plan.asReversed().forEach { (s, len, new) -> e.replace(s, s + len, new) }
        renumber(e, 0)
    }

    /** Numbered lines that follow each other count 1, 2, 3… again (after adding, removing or ending one). */
    fun renumber(e: Editable, from: Int = 0) {
        var s = lineStart(e, from)
        var n = 0
        val fixes = mutableListOf<Triple<Int, Int, String>>()
        while (true) {
            val m = NUM.find(line(e, s))
            if (m != null) {
                n++
                if (m.groupValues[1] != n.toString()) fixes += Triple(s, m.value.length, "$n. ")
            } else n = 0
            val end = lineEnd(e, s)
            if (end >= e.length) break
            s = end + 1
        }
        fixes.asReversed().forEach { (st, len, new) -> e.replace(st, st + len, new) }
    }

    /**
     * Enter was pressed (a new line starts at [at]): the next item of the list comes by itself, like in Word —
     * and Enter on an empty item ends the list. Returns where the cursor goes.
     */
    fun newLine(e: Editable, at: Int): Int {
        if (at <= 0 || at > e.length || e[at - 1] != '\n') return at
        val prevStart = lineStart(e, at - 1)
        val prev = line(e, prevStart).toString()
        val p = prefix(prev) ?: return at
        if (prev == p || prev == p.trimEnd()) {                 // an empty item: the list ends here
            e.replace(prevStart, at, "")
            renumber(e, 0)
            return prevStart
        }
        val next = when (kind(p)) {
            Kind.CHECK -> BOX
            Kind.RADIO -> RADIO
            Kind.BULLET -> BULLET
            else -> "${(NUM.find(prev)?.groupValues?.get(1)?.toIntOrNull() ?: 0) + 1}. "
        }
        e.insert(at, next)
        if (kind(p) == Kind.NUMBER) renumber(e, 0)
        return at + next.length
    }

    /** A tap at [offset]: on a ☐ it ticks, on a ○ it picks that choice (and un-picks the others next to it). */
    fun tap(e: Editable, offset: Int): Boolean {
        val s = lineStart(e, offset)
        if (offset - s > 1) return false
        val p = prefix(line(e, s)) ?: return false
        when (p) {
            BOX -> e.replace(s, s + 1, BOXED.substring(0, 1))
            BOXED -> e.replace(s, s + 1, BOX.substring(0, 1))
            RADIO, RADIOED -> {
                // the choices next to this one (lines above and below that are choices too)
                var top = s
                while (top > 0) {
                    val ps = lineStart(e, top - 1)
                    if (kind(prefix(line(e, ps))) != Kind.RADIO) break
                    top = ps
                }
                var i = top
                while (true) {
                    val pp = prefix(line(e, i))
                    if (kind(pp) != Kind.RADIO) break
                    val want = if (i == s) RADIOED else RADIO
                    if (pp != want) e.replace(i, i + 1, want.substring(0, 1))
                    val end = lineEnd(e, i)
                    if (end >= e.length) break
                    i = end + 1
                }
            }
            else -> return false
        }
        return true
    }

    // ------------------------------------------------------------------ bold, italic, underline, strikethrough, size

    enum class Style(val key: String) { BOLD("b"), ITALIC("i"), UNDERLINE("u"), STRIKE("s"), SIZE("z") }

    private fun make(st: Style, v: Float = 1f): Any = when (st) {
        Style.BOLD -> StyleSpan(Typeface.BOLD)
        Style.ITALIC -> StyleSpan(Typeface.ITALIC)
        Style.UNDERLINE -> UnderlineSpan()
        Style.STRIKE -> StrikethroughSpan()
        Style.SIZE -> RelativeSizeSpan(v)
    }

    private fun spansOf(t: Spanned, st: Style, a: Int, b: Int): List<Any> = when (st) {
        Style.BOLD -> t.getSpans(a, b, StyleSpan::class.java).filter { it.style == Typeface.BOLD }
        Style.ITALIC -> t.getSpans(a, b, StyleSpan::class.java).filter { it.style == Typeface.ITALIC }
        Style.UNDERLINE -> t.getSpans(a, b, UnderlineSpan::class.java).filter { it.javaClass == UnderlineSpan::class.java }
        Style.STRIKE -> t.getSpans(a, b, StrikethroughSpan::class.java).toList()
        Style.SIZE -> t.getSpans(a, b, RelativeSizeSpan::class.java).toList()
    }

    /** Whether every letter from [a] to [b] has the style (or, for no selection, what you type next will). */
    fun has(t: Spanned, st: Style, a: Int, b: Int): Boolean {
        if (a == b) return spansOf(t, st, maxOf(0, a - 1), a).any { sp ->
            val s0 = t.getSpanStart(sp); val e0 = t.getSpanEnd(sp)
            val growsAtEnd = (t.getSpanFlags(sp) and 0x0F) == 0x02          // typing at its end continues it
            (s0 == a && e0 == a) || (s0 < a && (a < e0 || (a == e0 && growsAtEnd)))
        }
        return (a until b).all { i -> spansOf(t, st, i, i + 1).any { t.getSpanStart(it) <= i && t.getSpanEnd(it) > i } }
    }

    /** Take the style off from [a] to [b], keeping it on either side. */
    private fun cut(e: Editable, st: Style, a: Int, b: Int) {
        spansOf(e, st, a, b).forEach { sp ->
            val s0 = e.getSpanStart(sp); val e0 = e.getSpanEnd(sp)
            val v = (sp as? RelativeSizeSpan)?.sizeChange ?: 1f
            if (e0 < a || s0 > b || (e0 == a && a != b) || (s0 == b && a != b)) return@forEach
            e.removeSpan(sp)
            if (s0 < a) e.setSpan(make(st, v), s0, a, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (e0 > b) e.setSpan(make(st, v), b, e0, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
    }

    /** B / I / U / S: on the selection; with nothing selected, for what you type next. */
    fun toggle(e: Editable, st: Style, a0: Int, b0: Int) {
        val a = minOf(a0, b0); val b = maxOf(a0, b0)
        if (has(e, st, a, b)) cut(e, st, a, b)
        else e.setSpan(make(st), a, b, if (a == b) Spanned.SPAN_INCLUSIVE_INCLUSIVE else Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
    }

    fun sizeAt(t: Spanned, a: Int, b: Int): Float =
        spansOf(t, Style.SIZE, maxOf(0, minOf(a, b) - if (a == b) 1 else 0), maxOf(a, b)).maxOfOrNull { (it as RelativeSizeSpan).sizeChange } ?: 1f

    /** A+ / A−: the selection's text a size bigger or smaller. */
    fun size(e: Editable, a0: Int, b0: Int, bigger: Boolean) {
        val a = minOf(a0, b0); val b = maxOf(a0, b0)
        val cur = sizeAt(e, a, b)
        val steps = listOf(0.75f, 0.85f, 1f, 1.25f, 1.5f, 1.8f, 2.2f)
        val i = steps.indexOfFirst { it >= cur - 0.01f }.let { if (it < 0) steps.lastIndex else it }
        val nv = steps[(if (bigger) i + 1 else i - 1).coerceIn(0, steps.lastIndex)]
        cut(e, Style.SIZE, a, b)
        if (nv != 1f) e.setSpan(make(Style.SIZE, nv), a, b, if (a == b) Spanned.SPAN_INCLUSIVE_INCLUSIVE else Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
    }

    /** The styles, to save beside the text. */
    fun save(t: Spanned): String {
        val out = JSONArray()
        Style.entries.forEach { st ->
            spansOf(t, st, 0, t.length).forEach { sp ->
                val s = t.getSpanStart(sp); val en = t.getSpanEnd(sp)
                if (en > s) out.put(JSONArray().put(s).put(en).put(st.key).apply {
                    if (sp is RelativeSizeSpan) put(sp.sizeChange.toDouble())
                })
            }
        }
        return out.toString()
    }

    /** Put saved styles back on the text. */
    fun apply(target: Spannable, json: String?) {
        if (json.isNullOrBlank()) return
        runCatching {
            val a = JSONArray(json)
            for (i in 0 until a.length()) {
                val r = a.getJSONArray(i)
                val s = r.getInt(0).coerceIn(0, target.length); val en = r.getInt(1).coerceIn(0, target.length)
                if (en <= s) continue
                val st = Style.entries.firstOrNull { it.key == r.getString(2) } ?: continue
                target.setSpan(make(st, r.optDouble(3, 1.0).toFloat()), s, en, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            }
        }
    }

    /** The note with its styles, for the widget. [dir]: 0 automatic, 1 right to left, 2 left to right. */
    fun styled(text: String, json: String?, dir: Int = 0): CharSequence {
        val b = SpannableStringBuilder(text)
        apply(b, json)
        if (dir != 0) {                         // the widget can't be told a direction: a mark at each line's start
            val mark = if (dir == 1) "‏" else "‎"
            var i = b.length
            while (i >= 0) {
                val s = lineStart(b, i)
                b.insert(s, mark)
                i = s - 1
            }
        }
        return b
    }
}
