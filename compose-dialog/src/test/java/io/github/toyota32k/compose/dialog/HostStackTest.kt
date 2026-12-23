package io.github.toyota32k.compose.dialog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HostStackTest {
    @Test
    fun lastResumedIsFront() {
        val s = HostStack<String>()
        assertNull(s.front.value)
        s.bringToFront("A")
        s.bringToFront("B")
        assertEquals("B", s.front.value)
        // A に戻る（B が閉じる前に A が RESUMED になることはないが、順番が入れ替わることを確認）
        s.bringToFront("A")
        assertEquals("A", s.front.value)
        assertEquals(2, s.size)
    }

    @Test
    fun removingFrontFallsBackToPrevious() {
        val s = HostStack<String>()
        s.bringToFront("A")
        s.bringToFront("B")
        s.remove("B")
        assertEquals("A", s.front.value)
        s.remove("A")
        assertNull(s.front.value)
    }

    @Test
    fun recreatedActivityReplacesOldHost() {
        // 回転：古いホストが外れてから、新しいホストが RESUMED になる
        val s = HostStack<String>()
        s.bringToFront("A1")
        s.remove("A1")
        assertNull(s.front.value)
        s.bringToFront("A2")
        assertEquals("A2", s.front.value)
    }

    @Test
    fun removingUnknownEntryKeepsFront() {
        val s = HostStack<String>()
        s.bringToFront("A")
        s.remove("X")
        assertEquals("A", s.front.value)
    }
}
