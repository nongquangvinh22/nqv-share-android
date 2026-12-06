package vn.nongquangvinh.nqvshare.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferProgressTest {
    @Test fun percentIsCalculatedFromBytesSent() {
        assertEquals(25, TransferProgress("a", "file.bin", 25, 100).percent)
    }

    @Test fun percentNeverExceedsOneHundred() {
        assertEquals(100, TransferProgress("a", "file.bin", 120, 100).percent)
    }

    @Test fun unknownLengthDoesNotDivideByZero() {
        assertEquals(0, TransferProgress("a", "file.bin", 500, 0).percent)
    }

    @Test fun completedChunkedTransferShowsOneHundredPercent() {
        assertEquals(
            100,
            TransferProgress(
                "a",
                "stream.zip",
                5_000,
                0,
                complete = true,
                finished = true
            ).percent
        )
    }

    @Test fun transferRateUsesDecimalMegabytesPerSecond() {
        val progress = TransferProgress(
            "a",
            "large.bin",
            sent = 1_000_000L,
            total = 2_000_000L,
            speedBytesPerSecond = 1_000_000L
        )
        assertEquals(1.0, progress.speedMegabytesPerSecond, 0.000001)
    }

    @Test fun interruptedTransferIsFinishedButNotComplete() {
        val progress = TransferProgress(
            "a",
            "partial.bin",
            sent = 50,
            total = 100,
            finished = true
        )
        assertEquals(false, progress.complete)
        assertEquals(true, progress.finished)
        assertEquals(50, progress.percent)
    }
}
