package com.latenighthack.ktstore

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocationClassifierTest {
    @Test fun posixRule() {
        assertTrue(isAbsoluteLocation("/a/b.db", windows = false))
        assertTrue(isAbsoluteLocation("/", windows = false))
        assertFalse(isAbsoluteLocation("a/b.db", windows = false))
        assertFalse(isAbsoluteLocation("", windows = false))
        assertFalse(isAbsoluteLocation("C:\\a", windows = false))
    }

    @Test fun windowsAbsolute() {
        assertTrue(isAbsoluteLocation("C:\\a", windows = true))
        assertTrue(isAbsoluteLocation("c:/a", windows = true))
        assertTrue(isAbsoluteLocation("\\\\server\\share\\db", windows = true))
        assertTrue(isAbsoluteLocation("//server/share/db", windows = true))
        assertTrue(isAbsoluteLocation("\\\\?\\C:\\long\\db", windows = true))
    }

    @Test fun windowsNotAbsolute() {
        assertFalse(isAbsoluteLocation("C:a", windows = true))
        assertFalse(isAbsoluteLocation("/a", windows = true))
        assertFalse(isAbsoluteLocation("a\\b", windows = true))
        assertFalse(isAbsoluteLocation("", windows = true))
        assertFalse(isAbsoluteLocation("\\\\server", windows = true))
        assertFalse(isAbsoluteLocation("\\\\\\share", windows = true))
        assertFalse(isAbsoluteLocation("1:\\a", windows = true))
    }
}
