package com.example.trnblackpearl.data.usb

import com.example.trnblackpearl.domain.model.ConnectionState
import com.example.trnblackpearl.domain.model.HardwareInfo
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

interface BlackPearlTransport {
    val connectionState: StateFlow<ConnectionState>
    val hardwareInfo: StateFlow<HardwareInfo?>
    val incomingPackets: SharedFlow<ByteArray>

    fun scanAndConnect()
    fun requestPermission()
    fun disconnect()
    suspend fun sendPacket(packet: ByteArray): Boolean
    fun release()
}
