package com.junkfood.seal.download.engine

import com.junkfood.seal.download.Task
import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Completed
import com.junkfood.seal.download.Task.DownloadState.Error
import com.junkfood.seal.download.Task.DownloadState.FetchingInfo
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.download.Task.RestartableAction.Download
import com.junkfood.seal.download.Task.RestartableAction.FetchInfo
import com.junkfood.seal.download.Task.TypeInfo
import com.junkfood.seal.util.DownloadUtil.DownloadPreferences
import com.junkfood.seal.util.VideoInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadQueueManagerResilienceTest {

    @Test
    fun `reconcileInterruptedDownloadState marks interrupted running task completed when output exists`() {
        val resolved =
            DownloadQueueManager.reconcileInterruptedDownloadState(
                previousState = Running(taskId = "t1", progress = 0.99f),
                completedFilePath = "/storage/emulated/0/Download/video.mp4",
            )
        assertEquals(Completed("/storage/emulated/0/Download/video.mp4"), resolved)
    }

    @Test
    fun `reconcileInterruptedDownloadState marks interrupted tasks paused instead of canceled`() {
        val runningResolved =
            DownloadQueueManager.reconcileInterruptedDownloadState(
                previousState = Running(taskId = "t1", progress = 0.45f),
                completedFilePath = null,
            )
        assertEquals(Canceled(action = Download, progress = 0.45f, isPaused = true), runningResolved)

        val fetchingResolved =
            DownloadQueueManager.reconcileInterruptedDownloadState(
                previousState = FetchingInfo(taskId = "t2"),
                completedFilePath = null,
            )
        assertEquals(Canceled(action = FetchInfo, isPaused = true), fetchingResolved)

        val readyResolved =
            DownloadQueueManager.reconcileInterruptedDownloadState(
                previousState = ReadyWithInfo,
                completedFilePath = null,
            )
        assertEquals(Canceled(action = Download, progress = null, isPaused = true), readyResolved)
    }

    @Test
    fun `reconcileInterruptedDownloadState preserves explicit user cancel and error states`() {
        val explicitCancel = Canceled(action = Download, progress = 0.3f, isPaused = false)
        assertEquals(
            explicitCancel,
            DownloadQueueManager.reconcileInterruptedDownloadState(explicitCancel, "/tmp/ignored.mp4"),
        )

        val err = Error(throwable = IllegalStateException("net"), action = Download)
        assertEquals(
            err,
            DownloadQueueManager.reconcileInterruptedDownloadState(err, "/tmp/ignored.mp4"),
        )
    }

    @Test
    fun `isEquivalentTask matches canonical url despite tracking params and separates formats`() {
        val baseVideo = DownloadPreferences.EMPTY
        val taskA =
            Task(
                url = "https://www.facebook.com/watch/?v=123456789&fbclid=abc",
                preferences = baseVideo,
            )
        val taskB =
            Task(
                url = "https://m.facebook.com/watch/?v=123456789",
                preferences = baseVideo,
            )
        val audioVariant =
            Task(
                url = "https://www.facebook.com/watch/?v=123456789",
                preferences = baseVideo.copy(extractAudio = true),
            )
        val formatVariant =
            Task(
                url = "https://www.facebook.com/watch/?v=123456789",
                preferences = baseVideo.copy(formatIdString = "137+140"),
            )

        assertTrue(DownloadQueueManager.isEquivalentTask(taskA, taskB))
        assertFalse(DownloadQueueManager.isEquivalentTask(taskA, audioVariant))
        assertFalse(DownloadQueueManager.isEquivalentTask(taskA, formatVariant))
    }

    @Test
    fun `isEquivalentTask distinguishes playlist indices and checks active states`() {
        val prefs = DownloadPreferences.EMPTY.copy(skipDownload = true, downloadSubtitle = true)
        val item1 =
            Task(
                url = "https://www.youtube.com/watch?v=aaa111&si=1",
                type = TypeInfo.Playlist(index = 1, playlistTitle = "Course", playlistUrl = "https://youtube.com/playlist?list=PL1&si=a"),
                preferences = prefs,
            )
        val item1Dup =
            Task(
                url = "https://www.youtube.com/watch?v=aaa111",
                type = TypeInfo.Playlist(index = 1, playlistTitle = "Course", playlistUrl = "https://www.youtube.com/playlist?list=PL1"),
                preferences = prefs,
            )
        val item2 =
            Task(
                url = "https://www.youtube.com/watch?v=bbb222",
                type = TypeInfo.Playlist(index = 2, playlistTitle = "Course", playlistUrl = "https://www.youtube.com/playlist?list=PL1"),
                preferences = prefs,
            )

        assertTrue(DownloadQueueManager.isEquivalentTask(item1, item1Dup))
        assertFalse(DownloadQueueManager.isEquivalentTask(item1, item2))
        assertTrue(DownloadQueueManager.isActiveOrQueued(Idle))
        assertTrue(DownloadQueueManager.isActiveOrQueued(ReadyWithInfo))
        assertTrue(DownloadQueueManager.isActiveOrQueued(Running(taskId = "x")))
        assertFalse(DownloadQueueManager.isActiveOrQueued(Canceled(action = Download, isPaused = true)))
        assertFalse(DownloadQueueManager.isActiveOrQueued(Completed("/tmp/a.srt")))
    }

    @Test
    fun `shouldSkipDuplicateEnqueue and pause reconciliation guard against duplicate downloads`() {
        val prefs = DownloadPreferences.EMPTY.copy(formatIdString = "137+140")
        val existingTask = Task(url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=1", preferences = prefs)
        val equivalentNew = Task(url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ", preferences = prefs)
        val forcedNew = Task(
            url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            preferences = prefs.copy(forceRedownload = true),
        )
        val completedState = Task.State(
            downloadState = Completed("/storage/emulated/0/Download/video.mp4"),
            videoInfo = null,
            viewState = Task.ViewState(url = existingTask.url, title = "Video"),
        )
        val canceledState = Task.State(
            downloadState = Canceled(action = Download, progress = 0.5f, isPaused = false),
            videoInfo = null,
            viewState = Task.ViewState(url = existingTask.url, title = "Video"),
        )

        assertTrue(
            DownloadQueueManager.shouldSkipDuplicateEnqueue(
                existingTask = existingTask,
                existingState = completedState,
                newTask = equivalentNew,
                existingFileExists = true,
            )
        )
        assertFalse(
            DownloadQueueManager.shouldSkipDuplicateEnqueue(
                existingTask = existingTask,
                existingState = completedState,
                newTask = equivalentNew,
                existingFileExists = false,
            )
        )
        assertFalse(
            DownloadQueueManager.shouldSkipDuplicateEnqueue(
                existingTask = existingTask,
                existingState = completedState,
                newTask = forcedNew,
                existingFileExists = true,
            )
        )
        assertFalse(
            DownloadQueueManager.shouldSkipDuplicateEnqueue(
                existingTask = existingTask,
                existingState = canceledState,
                newTask = equivalentNew,
                existingFileExists = true,
            )
        )

        assertTrue(
            DownloadQueueManager.canReconcilePauseToCompleted(
                state = Running(taskId = "t1", progress = 0.99f),
                isPaused = true,
                forceRedownload = false,
            )
        )
        assertFalse(
            DownloadQueueManager.canReconcilePauseToCompleted(
                state = Running(taskId = "t1", progress = 0.85f),
                isPaused = true,
                forceRedownload = false,
            )
        )
        assertFalse(
            DownloadQueueManager.canReconcilePauseToCompleted(
                state = Running(taskId = "t1", progress = 0.45f),
                isPaused = true,
                forceRedownload = false,
            )
        )
        assertFalse(
            DownloadQueueManager.canReconcilePauseToCompleted(
                state = ReadyWithInfo,
                isPaused = true,
                forceRedownload = false,
            )
        )
        assertFalse(
            DownloadQueueManager.canReconcilePauseToCompleted(
                state = Running(taskId = "t1", progress = 0.99f),
                isPaused = false,
                forceRedownload = false,
            )
        )

        assertTrue(DownloadQueueManager.isIntermediateStreamFileName("Lecture [abc123].f137.mp4"))
        assertTrue(DownloadQueueManager.isIntermediateStreamFileName("Lecture.f251.webm"))
        assertTrue(DownloadQueueManager.isIntermediateStreamFileName("Lecture.temp.mp4"))
        assertFalse(DownloadQueueManager.isIntermediateStreamFileName("Lecture [abc123].mp4"))
        assertFalse(DownloadQueueManager.isIntermediateStreamFileName("Lecture.f137_final.mp4"))
    }

    @Test
    fun `compactBackupEntries strips finished videoInfo while preserving active info and viewState`() {
        val prefs = DownloadPreferences.EMPTY
        val sampleInfo = VideoInfo(id = "vid1", title = "Sample Title")

        val completedTask = Task(url = "https://example.com/1", preferences = prefs, timeCreated = 100L)
        val errorTask = Task(url = "https://example.com/2", preferences = prefs, timeCreated = 200L)
        val canceledTask = Task(url = "https://example.com/3", preferences = prefs, timeCreated = 300L)
        val idleTask = Task(url = "https://example.com/4", preferences = prefs, timeCreated = 400L)
        val readyTask = Task(url = "https://example.com/5", preferences = prefs, timeCreated = 500L)
        val runningTask = Task(url = "https://example.com/6", preferences = prefs, timeCreated = 600L)
        val fetchingTask = Task(url = "https://example.com/7", preferences = prefs, timeCreated = 700L)

        val entries =
            mapOf(
                completedTask to
                    Task.State(
                        downloadState = Completed("/storage/emulated/0/Download/1.mp4"),
                        videoInfo = sampleInfo,
                        viewState = Task.ViewState(url = completedTask.url, title = "Done"),
                    ),
                errorTask to
                    Task.State(
                        downloadState = Error(throwable = IllegalStateException("fail"), action = Download),
                        videoInfo = sampleInfo,
                        viewState = Task.ViewState(url = errorTask.url, title = "Errored"),
                    ),
                canceledTask to
                    Task.State(
                        downloadState = Canceled(action = Download, progress = 0.2f, isPaused = true),
                        videoInfo = sampleInfo,
                        viewState = Task.ViewState(url = canceledTask.url, title = "Paused"),
                    ),
                idleTask to
                    Task.State(
                        downloadState = Idle,
                        videoInfo = sampleInfo,
                        viewState = Task.ViewState(url = idleTask.url, title = "Idle"),
                    ),
                readyTask to
                    Task.State(
                        downloadState = ReadyWithInfo,
                        videoInfo = sampleInfo,
                        viewState = Task.ViewState(url = readyTask.url, title = "Ready"),
                    ),
                runningTask to
                    Task.State(
                        downloadState = Running(taskId = "r1", progress = 0.5f),
                        videoInfo = sampleInfo,
                        viewState = Task.ViewState(url = runningTask.url, title = "Running"),
                    ),
                fetchingTask to
                    Task.State(
                        downloadState = FetchingInfo(taskId = "f1"),
                        videoInfo = sampleInfo,
                        viewState = Task.ViewState(url = fetchingTask.url, title = "Fetching"),
                    ),
            )

        val compacted = DownloadQueueManager.compactBackupEntries(entries)

        assertNull(compacted.getValue(completedTask).videoInfo)
        assertEquals("Done", compacted.getValue(completedTask).viewState.title)
        assertNull(compacted.getValue(errorTask).videoInfo)
        assertNull(compacted.getValue(canceledTask).videoInfo)
        assertNull(compacted.getValue(idleTask).videoInfo)

        assertNotNull(compacted.getValue(readyTask).videoInfo)
        assertNotNull(compacted.getValue(runningTask).videoInfo)
        assertNotNull(compacted.getValue(fetchingTask).videoInfo)
    }

    @Test
    fun `compactBackupEntries trims excess entries prioritizing active and newest tasks`() {
        val prefs = DownloadPreferences.EMPTY
        val oldActive = Task(url = "https://example.com/active", preferences = prefs, timeCreated = 10L)
        val oldCompleted = Task(url = "https://example.com/old", preferences = prefs, timeCreated = 20L)
        val newestCompleted = Task(url = "https://example.com/new", preferences = prefs, timeCreated = 500L)

        val entries =
            mapOf(
                oldCompleted to
                    Task.State(
                        downloadState = Completed("/tmp/old.mp4"),
                        videoInfo = null,
                        viewState = Task.ViewState(url = oldCompleted.url, title = "Old"),
                    ),
                oldActive to
                    Task.State(
                        downloadState = ReadyWithInfo,
                        videoInfo = VideoInfo(id = "a", title = "Active"),
                        viewState = Task.ViewState(url = oldActive.url, title = "Active"),
                    ),
                newestCompleted to
                    Task.State(
                        downloadState = Completed("/tmp/new.mp4"),
                        videoInfo = null,
                        viewState = Task.ViewState(url = newestCompleted.url, title = "New"),
                    ),
            )

        val compacted = DownloadQueueManager.compactBackupEntries(entries, maxSize = 2)

        assertEquals(2, compacted.size)
        assertTrue(compacted.containsKey(oldActive))
        assertTrue(compacted.containsKey(newestCompleted))
        assertFalse(compacted.containsKey(oldCompleted))
    }
}
