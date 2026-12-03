package io.github.ilukezippo.dragwheel

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

class BasicsTest {
    @Test fun sizes() {
        assertEquals("512 B", humanSize(512))
        assertEquals("1.5 KB", humanSize(1536))
        assertEquals("", humanSize(-1))
    }

    @Test fun uniqueNames() {
        val dir = Files.createTempDirectory("dw").toFile()
        assertEquals("photo.jpg", Storage.uniqueIn(dir, "photo.jpg").name)
        File(dir, "photo.jpg").writeText("x")
        assertEquals("photo (2).jpg", Storage.uniqueIn(dir, "photo.jpg").name)
        File(dir, "photo (2).jpg").writeText("x")
        assertEquals("photo (3).jpg", Storage.uniqueIn(dir, "photo.jpg").name)
        File(dir, "notes").mkdirs()
        assertEquals("notes (2)", Storage.uniqueIn(dir, "notes").name)
    }

    @Test fun printSizes() {
        assertEquals(1800 to 1200, PrintSizes.pixels(6.0, 4.0))          // 4×6 in at 300 dpi
        assertEquals(17, PrintSizes.all.size)
    }

    @Test fun kinds() {
        assertEquals(Kind.ARCHIVE, kindOf("application/octet-stream", "rar"))
        assertEquals(Kind.TEXT, kindOf("application/octet-stream", "srt"))
    }
}
