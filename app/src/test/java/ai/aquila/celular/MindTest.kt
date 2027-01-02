package ai.aquila.celular

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A rede da AQUILA no celular lê igual ao treino (treino/treinar.py grava mente-confere.txt). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MindTest {
    @Before fun setUp() = Mind.load(RuntimeEnvironment.getApplication())

    @Test fun readsLikeTheTraining() {
        val lines = javaClass.getResource("/mente-confere.txt")!!.readText().lines().filter { it.isNotBlank() }
        assertTrue(lines.size > 150)
        for (line in lines) {
            val (text, area, sure, tone, clear) = line.split('|')
            val read = Mind.read(text)!!
            assertEquals(text, sure.toFloat(), read.sure, .01f)
            assertEquals(text, clear.toFloat(), read.clear, .01f)
            if (sure.toFloat() > .5f) assertEquals(text, area, read.area?.label ?: "pesquisa")
            if (clear.toFloat() > .5f) assertEquals(text, tone.toInt(), read.tone.ordinal)
        }
    }

    @Test fun emptyAndStrangeTextIsSafe() {
        for (text in listOf("", "   ", "!!!", "😀")) assertNull(Mind.read(text))
        assertNotNull(Mind.read("a".repeat(5000)))
    }

    @Test fun everyAreaHasWords() {
        for (area in Area.entries) for (tone in Mood.entries) assertTrue("$area $tone", area.lines(tone).size >= 2)
    }
}
