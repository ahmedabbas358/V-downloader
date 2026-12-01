package com.junkfood.seal.util

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferenceAndFileHelperTest {

    @Test
    fun resolveUniqueSiblingFile_avoidsCollisionsAndHandlesExtensionlessFiles() {
        val tempDir = Files.createTempDirectory("vdl_unique_file_test").toFile()
        try {
            val first = FileUtil.resolveUniqueSiblingFile(tempDir, "clip_trimmed", "mp4")
            assertEquals("clip_trimmed.mp4", first.name)
            assertTrue(first.createNewFile())

            val second = FileUtil.resolveUniqueSiblingFile(tempDir, "clip_trimmed", ".mp4")
            assertEquals("clip_trimmed_1.mp4", second.name)
            assertTrue(second.createNewFile())

            val third = FileUtil.resolveUniqueSiblingFile(tempDir, "clip_trimmed", "mp4")
            assertEquals("clip_trimmed_2.mp4", third.name)

            val noExtFirst = FileUtil.resolveUniqueSiblingFile(tempDir, "audio_trimmed", "")
            assertEquals("audio_trimmed", noExtFirst.name)
            assertTrue(noExtFirst.createNewFile())

            val noExtSecond = FileUtil.resolveUniqueSiblingFile(tempDir, "audio_trimmed", "")
            assertEquals("audio_trimmed_1", noExtSecond.name)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun formatSubtitleLanguage_mapsBlankAndAllTokenUniformly() {
        assertTrue(PreferenceStrings.isAllSubtitleLanguages(""))
        assertTrue(PreferenceStrings.isAllSubtitleLanguages("   "))
        assertTrue(PreferenceStrings.isAllSubtitleLanguages("all"))
        assertTrue(PreferenceStrings.isAllSubtitleLanguages("ALL"))
        assertFalse(PreferenceStrings.isAllSubtitleLanguages("en.*,.*-orig"))

        assertEquals("All languages", PreferenceStrings.formatSubtitleLanguage("", "All languages"))
        assertEquals("All languages", PreferenceStrings.formatSubtitleLanguage("all", "All languages"))
        assertEquals("كل اللغات", PreferenceStrings.formatSubtitleLanguage("ALL", "كل اللغات"))
        assertEquals("ar", PreferenceStrings.formatSubtitleLanguage("ar", "All languages"))
        assertEquals(
            "en.*,.*-orig",
            PreferenceStrings.formatSubtitleLanguage("en.*,.*-orig", "All languages"),
        )
    }

    @Test
    fun isBackgroundAllowed_blocksExecutionWithoutPermission() {
        assertFalse(
            PermissionManager.isBackgroundAllowed(
                notificationsEnabledByOs = false,
                notificationPrefEnabled = true,
                postNotificationsGranted = true,
                batteryOptimizationIgnored = true,
                isPlayBuild = false,
            )
        )
        assertFalse(
            PermissionManager.isBackgroundAllowed(
                notificationsEnabledByOs = true,
                notificationPrefEnabled = true,
                postNotificationsGranted = false,
                batteryOptimizationIgnored = true,
                isPlayBuild = true,
            )
        )
        assertFalse(
            PermissionManager.isBackgroundAllowed(
                notificationsEnabledByOs = true,
                notificationPrefEnabled = false,
                postNotificationsGranted = true,
                batteryOptimizationIgnored = true,
                isPlayBuild = true,
            )
        )
        assertFalse(
            PermissionManager.isBackgroundAllowed(
                notificationsEnabledByOs = true,
                notificationPrefEnabled = true,
                postNotificationsGranted = true,
                batteryOptimizationIgnored = false,
                isPlayBuild = false,
                requireBatteryExemption = true,
            )
        )
        assertTrue(
            PermissionManager.isBackgroundAllowed(
                notificationsEnabledByOs = true,
                notificationPrefEnabled = true,
                postNotificationsGranted = true,
                batteryOptimizationIgnored = false,
                isPlayBuild = true,
                requireBatteryExemption = true,
            )
        )
    }

    @Test
    fun shouldDispatchProgressUpdate_throttlesNoiseWithoutDroppingMilestones() {
        assertTrue(shouldDispatchProgressUpdate(null, null, 0, 1000L))
        assertFalse(shouldDispatchProgressUpdate(25, 1000L, 25, 1100L))
        assertFalse(shouldDispatchProgressUpdate(25, 1000L, 26, 1250L))
        assertTrue(shouldDispatchProgressUpdate(25, 1000L, 27, 1100L))
        assertTrue(shouldDispatchProgressUpdate(25, 1000L, 25, 1500L))
        assertTrue(shouldDispatchProgressUpdate(10, 1000L, 0, 1050L))
        assertTrue(shouldDispatchProgressUpdate(94, 1000L, 95, 1050L))
    }
}
