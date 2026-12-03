package com.latenighthack.ktstore

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DesktopLocationTest {
    @Test fun relativeLocationIsRejectedNamingThePath() {
        val error = assertFailsWith<IllegalArgumentException> { resolveLocation("relative.db") }
        assertTrue(error.message!!.contains("relative.db"))
    }
}
