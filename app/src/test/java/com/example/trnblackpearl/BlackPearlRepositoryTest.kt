package com.example.trnblackpearl

import com.example.trnblackpearl.data.protocol.BlackPearlProtocol
import com.example.trnblackpearl.data.repository.BlackPearlRepository
import com.example.trnblackpearl.domain.model.AmpTopology
import com.example.trnblackpearl.domain.model.DigitalFilter
import com.example.trnblackpearl.domain.model.EqBand
import com.example.trnblackpearl.domain.model.FilterType
import com.example.trnblackpearl.domain.model.GainMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlackPearlRepositoryTest {

    @Test
    fun syncAllReadsAllHardwareRegistersAndBands() = runBlocking {
        val fake = FakeBlackPearlTransport()
        val repo = BlackPearlRepository(
            transport = fake,
            writeCoalesceMs = 15L,
            autoFlashDelayMs = 80L,
            flashCommitWaitMs = 10L,
            balanceGapMs = 1L,
            syncTimeoutMs = 150L
        )
        try {
            val snapshot = repo.syncAll()
            assertNotNull(snapshot)
            assertEquals("0.6", snapshot!!.firmware)
            assertEquals(DigitalFilter.FAST_PC, snapshot.digitalFilter)
            assertEquals(GainMode.HIGH, snapshot.gainMode)
            assertEquals(AmpTopology.CLASS_AB, snapshot.ampTopology)
            assertEquals(-3, snapshot.micGainDb)
            assertEquals(2, snapshot.balance)
            assertEquals(10, snapshot.peqBands.size)
        } finally {
            repo.close()
        }
    }

    @Test
    fun coalescedWritesSendTempLatchAndDebouncedFlash() = runBlocking {
        val fake = FakeBlackPearlTransport()
        val repo = BlackPearlRepository(
            transport = fake,
            writeCoalesceMs = 20L,
            autoFlashDelayMs = 80L,
            flashCommitWaitMs = 5L,
            balanceGapMs = 1L
        )
        try {
            fake.sentPackets.clear()
            repo.queueBandWrite(0, EqBand(FilterType.PK, 63.0, 1.0, 3.0, true))
            repo.queueBandWrite(1, EqBand(FilterType.PK, 125.0, 1.0, -2.0, true))
            repo.queueVolumeWrite(0)

            delay(180L)

            val writeCmds = fake.sentPackets
                .filter { it[1] == BlackPearlProtocol.OP_WRITE }
                .map { it[2].toInt() and 0xFF }

            assertTrue("Expected PEQ writes", writeCmds.contains(BlackPearlProtocol.CMD_PEQ_VALUES))
            assertTrue("Expected volume write", writeCmds.contains(BlackPearlProtocol.CMD_GLOBAL_GAIN))
            assertTrue("Expected temp latch", writeCmds.contains(BlackPearlProtocol.CMD_TEMP_WRITE))
            assertTrue("Expected flash commit", writeCmds.contains(BlackPearlProtocol.CMD_FLASH_EQ))
        } finally {
            repo.close()
        }
    }

    @Test
    fun factoryResetRestoresAllHardwareDefaultsAndCommitsFlash() = runBlocking {
        val fake = FakeBlackPearlTransport().apply {
            digitalFilter = DigitalFilter.NOS
            gainMode = GainMode.HIGH
            ampTopology = AmpTopology.CLASS_AB
            micGainDb = 10
            balance = -8
        }
        val repo = BlackPearlRepository(
            transport = fake,
            writeCoalesceMs = 15L,
            autoFlashDelayMs = 5000L,
            flashCommitWaitMs = 5L,
            balanceGapMs = 1L
        )
        try {
            fake.sentPackets.clear()
            repo.factoryReset()

            assertEquals(DigitalFilter.FAST_PC, fake.digitalFilter)
            assertEquals(GainMode.LOW, fake.gainMode)
            assertEquals(AmpTopology.CLASS_H, fake.ampTopology)
            assertEquals(0, fake.micGainDb)
            assertEquals(0, fake.balance)
            assertTrue(fake.bands.all { it.gain == 0.0 })
            assertTrue(
                fake.sentPackets.any {
                    it[1] == BlackPearlProtocol.OP_WRITE &&
                        (it[2].toInt() and 0xFF) == BlackPearlProtocol.CMD_FLASH_EQ
                }
            )
        } finally {
            repo.close()
        }
    }
}
