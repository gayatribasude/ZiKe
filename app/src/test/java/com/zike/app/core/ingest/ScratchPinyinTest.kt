package com.zike.app.core.ingest

import com.zike.app.core.pinyin.Syllables
import org.junit.Test

class ScratchPinyinTest {
    @Test
    fun probe() {
        val s = "yinwein"
        for (i in s.indices) {
            val c = s.removeRange(i, i + 1)
            println("DEL $i $c RUN=${Syllables.isRun(c)} SEG=${Syllables.segment(c)}")
        }
    }
}
