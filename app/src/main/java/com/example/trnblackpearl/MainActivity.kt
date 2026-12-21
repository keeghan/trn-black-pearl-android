package com.example.trnblackpearl

import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.trnblackpearl.ui.TrnBlackPearlApp
import com.example.trnblackpearl.ui.theme.TrnBlackPearlTheme
import com.example.trnblackpearl.ui.viewmodel.BlackPearlViewModel
import com.example.trnblackpearl.ui.viewmodel.BlackPearlViewModelFactory

class MainActivity : ComponentActivity() {

    private val viewModel: BlackPearlViewModel by viewModels {
        BlackPearlViewModelFactory(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            viewModel.onUsbDeviceAttached()
        }
        setContent {
            TrnBlackPearlTheme {
                TrnBlackPearlApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            viewModel.onUsbDeviceAttached()
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.setForeground(true)
    }

    override fun onStop() {
        viewModel.setForeground(false)
        super.onStop()
    }
}
