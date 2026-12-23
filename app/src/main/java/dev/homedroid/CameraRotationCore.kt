package dev.homedroid

import kotlin.math.abs

/** Angles reported by OrientationEventListener are clockwise, unlike Display.getRotation(). */
class CameraRotationCore(private val sensor: Int, private val front: Boolean, private val external: Boolean) {
    /** External cameras are not fixed to the phone. Manual correction is always clockwise. */
    fun degrees(device: Int, offset: Int = 0): Int {
        val turn = when {
            external -> 0
            front -> -device
            else -> device
        }
        return (sensor + turn + offset + 360) % 360
    }

    companion object {
        /** Keep the last stable quadrant when flat or within five degrees of a boundary. */
        fun quadrant(previous: Int?, reading: Int): Int? {
            if (reading !in 0..359) return previous
            if (previous != null && abs((reading - previous + 540) % 360 - 180) < 50) return previous
            return ((reading + 45) / 90 * 90) % 360
        }
    }
}
