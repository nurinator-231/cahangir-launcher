package com.cahangir.launcher.core.system

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryProbeTest {
    @Test fun addsUpByKind() {
        val s = """
            12c00000-52c00000 rw-p 00000000 00:00 0                                  [anon:dalvik-main space (region space)]
            Rss:               20480 kB
            Pss:               20480 kB
            SwapPss:            1024 kB
            7a10000000-7a10100000 rw-p 00000000 00:00 0                              [anon:scudo:primary]
            Pss:                 512 kB
            7a20000000-7a20100000 rw-p 00000000 00:00 0                              [anon:scudo:secondary]
            Pss:                 256 kB
            7b00000000-7b00100000 rw-s 1000 00:05 9                                  /dev/kgsl-3d0
            Pss:                 100 kB
            7c00000000-7c00100000 r-xp 00000000 fe:01 1234                           /system/lib64/libhwui.so
            Pss:                  90 kB
            7d00000000-7d00100000 rw-p 00000000 00:00 0
            Pss:                   7 kB
        """.trimIndent()
        assertEquals(
            listOf("java objects" to 21504, "native" to 768, "graphics driver" to 100, "libraries" to 90, "other" to 7),
            MemoryProbe.parts(s.lineSequence()),
        )
    }
}
