// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskNotificationDeciderTest {

    private fun task(id: String, status: TaskStatus, progress: Float = 0.5f) = FileTask(
        id = id,
        type = TaskType.EXTRACT,
        title = "Extract archive.7z",
        sourcePaths = listOf("/sdcard/Download/archive.7z"),
        destPath = "/sdcard/Download/archive",
        progress = progress,
        status = status,
    )

    @Test
    fun completedOrCancelledTaskAt100PercentAlwaysDismissesNotification() {
        val completed = task("t1", TaskStatus.COMPLETED, progress = 1f)
        val d1 = TaskNotificationDecider.decide(
            tasks = listOf(completed),
            stopping = false,
            nowMs = 1_000L,
            lastNotifAt = 500L,
            lastTaskId = "t1",
            lastStatus = TaskStatus.RUNNING,
        )
        assertEquals(NotificationDecision.Dismiss, d1)

        val cancelled = task("t1", TaskStatus.CANCELLED, progress = 1f)
        val d2 = TaskNotificationDecider.decide(
            tasks = listOf(cancelled),
            stopping = false,
            nowMs = 1_000L,
            lastNotifAt = 500L,
            lastTaskId = "t1",
            lastStatus = TaskStatus.RUNNING,
        )
        assertEquals(NotificationDecision.Dismiss, d2)

        val failed = task("t1", TaskStatus.FAILED, progress = 0.7f)
        val d3 = TaskNotificationDecider.decide(
            tasks = listOf(failed),
            stopping = false,
            nowMs = 1_000L,
            lastNotifAt = 500L,
            lastTaskId = "t1",
            lastStatus = TaskStatus.RUNNING,
        )
        assertEquals(NotificationDecision.Dismiss, d3)
    }

    @Test
    fun lateProgressCallbackWhileStoppingNeverRepostsNotification() {
        val running100 = task("t1", TaskStatus.RUNNING, progress = 1f)
        val decision = TaskNotificationDecider.decide(
            tasks = listOf(running100),
            stopping = true,
            nowMs = 2_000L,
            lastNotifAt = 1_000L,
            lastTaskId = "t1",
            lastStatus = TaskStatus.RUNNING,
        )
        assertEquals(NotificationDecision.Dismiss, decision)
    }

    @Test
    fun runningTaskThrottlesWithinIntervalAndShowsOnStateChange() {
        val running = task("t1", TaskStatus.RUNNING, progress = 0.4f)
        val first = TaskNotificationDecider.decide(
            tasks = listOf(running),
            stopping = false,
            nowMs = 1_000L,
            lastNotifAt = 0L,
            lastTaskId = null,
            lastStatus = null,
        )
        assertTrue(first is NotificationDecision.Show)

        val throttled = TaskNotificationDecider.decide(
            tasks = listOf(running.copy(progress = 0.45f)),
            stopping = false,
            nowMs = 1_100L,
            lastNotifAt = 1_000L,
            lastTaskId = "t1",
            lastStatus = TaskStatus.RUNNING,
        )
        assertEquals(NotificationDecision.ThrottleSkip, throttled)

        val paused = TaskNotificationDecider.decide(
            tasks = listOf(running.copy(status = TaskStatus.PAUSED)),
            stopping = false,
            nowMs = 1_120L,
            lastNotifAt = 1_000L,
            lastTaskId = "t1",
            lastStatus = TaskStatus.RUNNING,
        )
        assertTrue(paused is NotificationDecision.Show)
        assertEquals(TaskStatus.PAUSED, (paused as NotificationDecision.Show).activeTask?.status)
    }
}
