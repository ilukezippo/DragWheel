package io.github.ilukezippo.dragwheel

import android.text.SpannableStringBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class NoteFormatTest {
    private fun ed(s: String) = SpannableStringBuilder(s)

    @Test fun checklistOnTwoLines() {
        val e = ed("Milk\nBread")
        NoteFormat.toggleList(e, 0, e.length, NoteFormat.Kind.CHECK)
        assertEquals("☐ Milk\n☐ Bread", e.toString())
        NoteFormat.toggleList(e, 0, e.length, NoteFormat.Kind.CHECK)
        assertEquals("Milk\nBread", e.toString())
    }

    @Test fun numberingAndEnter() {
        val e = ed("one")
        NoteFormat.toggleList(e, 1, 1, NoteFormat.Kind.NUMBER)
        assertEquals("1. one", e.toString())
        e.append("\n")
        val c = NoteFormat.newLine(e, e.length)
        assertEquals("1. one\n2. ", e.toString()); assertEquals(e.length, c)
        e.append("two\n")
        NoteFormat.newLine(e, e.length)
        assertEquals("1. one\n2. two\n3. ", e.toString())
        e.append("\n")                                   // Enter on the empty "3. " ends the list
        val c2 = NoteFormat.newLine(e, e.length)
        assertEquals("1. one\n2. two\n", e.toString()); assertEquals(e.length, c2)
    }

    @Test fun enterInTheMiddleRenumbers() {
        val e = ed("1. a\n2. b")
        e.insert(4, "\n")                                // after "1. a"
        NoteFormat.newLine(e, 5)
        assertEquals("1. a\n2. \n3. b", e.toString())
    }

    @Test fun bulletsReplaceChecklist() {
        val e = ed("☐ x\n☑ y")
        NoteFormat.toggleList(e, 0, e.length, NoteFormat.Kind.BULLET)
        assertEquals("• x\n• y", e.toString())
    }

    @Test fun tapTicksAndPicks() {
        val e = ed("☐ a\n○ r1\n○ r2\n○ r3")
        assertTrue(NoteFormat.tap(e, 0)); assertEquals("☑ a\n○ r1\n○ r2\n○ r3", e.toString())
        assertTrue(NoteFormat.tap(e, 0)); assertEquals("☐ a\n○ r1\n○ r2\n○ r3", e.toString())
        val r2 = e.indexOf("○ r2")
        assertTrue(NoteFormat.tap(e, r2)); assertEquals("☐ a\n○ r1\n◉ r2\n○ r3", e.toString())
        assertTrue(NoteFormat.tap(e, e.indexOf("○ r3"))); assertEquals("☐ a\n○ r1\n○ r2\n◉ r3", e.toString())
        assertFalse(NoteFormat.tap(e, 2))
    }

    @Test fun boldOnAndOffAndSaved() {
        val e = ed("hello world")
        NoteFormat.toggle(e, NoteFormat.Style.BOLD, 0, 5)
        assertTrue(NoteFormat.has(e, NoteFormat.Style.BOLD, 0, 5))
        assertFalse(NoteFormat.has(e, NoteFormat.Style.BOLD, 0, 6))
        NoteFormat.toggle(e, NoteFormat.Style.BOLD, 1, 3)       // un-bold "el": "h" and "lo" stay bold
        assertTrue(NoteFormat.has(e, NoteFormat.Style.BOLD, 0, 1)); assertFalse(NoteFormat.has(e, NoteFormat.Style.BOLD, 1, 3))
        assertTrue(NoteFormat.has(e, NoteFormat.Style.BOLD, 3, 5))
        val saved = NoteFormat.save(e)
        val back = ed("hello world"); NoteFormat.apply(back, saved)
        assertEquals(saved, NoteFormat.save(back))
    }

    @Test fun boldForWhatYouTypeNext() {
        val e = ed("ab")
        NoteFormat.toggle(e, NoteFormat.Style.BOLD, 2, 2)
        assertTrue(NoteFormat.has(e, NoteFormat.Style.BOLD, 2, 2))
        e.insert(2, "CD")
        assertTrue(NoteFormat.has(e, NoteFormat.Style.BOLD, 2, 4)); assertFalse(NoteFormat.has(e, NoteFormat.Style.BOLD, 0, 2))
        NoteFormat.toggle(e, NoteFormat.Style.BOLD, 4, 4)       // off again: "ef" isn't bold
        e.insert(4, "ef")
        assertTrue(NoteFormat.has(e, NoteFormat.Style.BOLD, 2, 4)); assertFalse(NoteFormat.has(e, NoteFormat.Style.BOLD, 4, 6))
    }

    @Test fun sizesStep() {
        val e = ed("abc")
        NoteFormat.size(e, 0, 3, true)
        assertEquals(1.25f, NoteFormat.sizeAt(e, 0, 3), 0.001f)
        NoteFormat.size(e, 0, 3, false)
        assertEquals(1f, NoteFormat.sizeAt(e, 0, 3), 0.001f)
    }

    @Test fun styledForWidgetKeepsSpansAfterMarks() {
        val e = ed("ab\ncd"); NoteFormat.toggle(e, NoteFormat.Style.BOLD, 3, 5)
        val s = NoteFormat.styled(e.toString(), NoteFormat.save(e), 1) as android.text.Spanned
        assertEquals("‏ab\n‏cd", s.toString())
        val sp = s.getSpans(0, s.length, android.text.style.StyleSpan::class.java).single()
        assertEquals(5, s.getSpanStart(sp)); assertEquals(7, s.getSpanEnd(sp))
    }
}
