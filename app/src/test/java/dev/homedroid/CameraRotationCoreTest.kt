package dev.homedroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CameraRotationCoreTest {
    private val rear = CameraRotationCore(90, front = false, external = false)
    private val front = CameraRotationCore(270, front = true, external = false)
    private val usb = CameraRotationCore(0, front = false, external = true)

    @Test fun phoneTurnsAreRelativeToTheLensAndOffsetsAreAppliedOnce() {
        val turns = listOf(0, 90, 180, 270)
        assertEquals(listOf(90, 180, 270, 0), turns.map { rear.degrees(it) })
        assertEquals(listOf(270, 180, 90, 0), turns.map { front.degrees(it) })
        for (offset in turns) for (turn in turns) {
            assertEquals((rear.degrees(turn) + offset) % 360, rear.degrees(turn, offset))
            assertEquals((front.degrees(turn) + offset) % 360, front.degrees(turn, offset))
            assertEquals(offset, usb.degrees(turn, offset))
        }
        assertEquals(90, CameraRotationCore(0, true, false).degrees(270))
    }

    @Test fun flatOrInvalidReadingsKeepThePreviousDirection() {
        for (invalid in listOf(-1, -90, 360, 999)) {
            assertNull(CameraRotationCore.quadrant(null, invalid))
            assertEquals(270, CameraRotationCore.quadrant(270, invalid))
        }
    }

    @Test fun firstReadingUsesNearestQuadrantThenIgnoresBoundaryJitter() {
        assertEquals(0, CameraRotationCore.quadrant(null, 359))
        assertEquals(90, CameraRotationCore.quadrant(null, 47))
        var last: Int? = null
        val trace = listOf(0, 44, 49, 50, 46, 41, 40, 311, 310, 319, 320, 180, 0)
        assertEquals(listOf(0, 0, 0, 90, 90, 90, 0, 0, 270, 270, 0, 180, 0), trace.map {
            last = CameraRotationCore.quadrant(last, it)
            last
        })
    }
}
