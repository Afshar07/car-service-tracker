package com.afshar.carservicetracker

import org.junit.Assert.*
import org.junit.Test

class AppUpdateChecksTest {
    @Test fun comparesNumericStableVersions() {
        assertTrue(AppUpdateChecks.isNewer("v1.10.0", "1.9.9"))
        assertFalse(AppUpdateChecks.isNewer("v1.1.0", "1.1.0"))
        assertFalse(AppUpdateChecks.isNewer("v1.1.0", "1.2.0"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonStableOrPathVersions() {
        AppUpdateChecks.isNewer("v2.0.0-rc.1", "1.1.0")
    }

    @Test fun exactChecksumAssetName() {
        val hash = "a".repeat(64)
        assertEquals(hash, AppUpdateChecks.parseChecksum("$hash  car-service-tracker-v1.2.0.apk\n", "car-service-tracker-v1.2.0.apk"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDifferentChecksumAsset() {
        AppUpdateChecks.parseChecksum("${"a".repeat(64)}  other.apk", "car-service-tracker-v1.2.0.apk")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMalformedDigest() {
        AppUpdateChecks.parseChecksum("bad  car-service-tracker-v1.2.0.apk", "car-service-tracker-v1.2.0.apk")
    }
}
