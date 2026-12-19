package com.spamfilter.app.data

import org.junit.Assert.*
import org.junit.Test

class DownloadMonitorTest {
    @Test fun transfersKeepIndependentProgress() {
        DownloadMonitor.queue("test-full", "full.zip")
        DownloadMonitor.queue("test-delta", "delta.zip")
        DownloadMonitor.progress("test-full", 100, 400)
        DownloadMonitor.progress("test-delta", 60, 100)
        assertEquals(0.25f, DownloadMonitor.state.value.getValue("test-full").progress!!, 0.001f)
        assertEquals(0.6f, DownloadMonitor.state.value.getValue("test-delta").progress!!, 0.001f)
        DownloadMonitor.finish("test-delta", false, "HTTP 503")
        assertEquals(DownloadPhase.DOWNLOADING, DownloadMonitor.state.value.getValue("test-full").phase)
        assertEquals(DownloadPhase.FAILED, DownloadMonitor.state.value.getValue("test-delta").phase)
        DownloadMonitor.finish("test-full", true)
        assertEquals(DownloadPhase.COMPLETE, DownloadMonitor.state.value.getValue("test-full").phase)
    }

    @Test fun interruptionOnlyMarksPendingTransfers() {
        DownloadMonitor.queue("cancel-queued", "queued.zip")
        DownloadMonitor.queue("cancel-running", "running.zip")
        DownloadMonitor.queue("cancel-done", "done.zip")
        DownloadMonitor.progress("cancel-running", 20, 100)
        DownloadMonitor.finish("cancel-done", true)
        DownloadMonitor.failPending(listOf("cancel-queued", "cancel-running", "cancel-done"), "Annullato")
        assertEquals(DownloadPhase.FAILED, DownloadMonitor.state.value.getValue("cancel-queued").phase)
        assertEquals(DownloadPhase.FAILED, DownloadMonitor.state.value.getValue("cancel-running").phase)
        assertEquals(DownloadPhase.COMPLETE, DownloadMonitor.state.value.getValue("cancel-done").phase)
    }

    @Test fun unknownLengthNeverInventsPercentage() {
        val item = DownloadItem("unknown", "unknown.zip", bytes = 42, total = -1)
        assertNull(item.progress)
    }
}
