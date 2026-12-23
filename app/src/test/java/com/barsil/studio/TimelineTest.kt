package com.barsil.studio

import com.barsil.studio.project.*
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineTest {
    private val clips = listOf(Clip("a", 4000), Clip("b", 2000))

    @Test fun split() {
        val r = clips.split(1000)
        assertEquals(listOf(1000L, 3000L, 2000L), r.map { it.lengthMs })
    }
    @Test fun trim() {
        assertEquals(3000L, clips.trimStart(1000)[0].lengthMs)
        assertEquals(500L, clips.trimEnd(4500)[1].lengthMs)
    }
    @Test fun locate() = assertEquals(1 to 500L, clips.locate(4500))
}
