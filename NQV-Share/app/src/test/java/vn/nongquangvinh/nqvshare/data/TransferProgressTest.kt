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
}
