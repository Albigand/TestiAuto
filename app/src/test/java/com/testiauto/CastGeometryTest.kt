package com.testiauto

import com.testiauto.cast.CastGeometry
import org.junit.Assert.assertEquals
import org.junit.Test

class CastGeometryTest {

    @Test
    fun largeScreensAreReducedKeepingProportions() {
        assertEquals(864 to 1920, CastGeometry.limit(1440, 3200))
        assertEquals(1080 to 1920, CastGeometry.limit(1080, 1920))
    }

    @Test
    fun videoFitsTheCarScreen() {
        assertEquals(1280 to 576, CastGeometry.fit(2400, 1080, 1280, 720))
        assertEquals(324 to 720, CastGeometry.fit(1080, 2400, 1280, 720))
    }
}
