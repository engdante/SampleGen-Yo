package com.samplegen.yo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.samplegen.yo.ui.MainScreen
import com.samplegen.yo.ui.MainViewModel
import com.samplegen.yo.ui.SampleGenTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SampleGenTheme { MainScreen(vm) } }
        if (savedInstanceState == null) handleShare(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.take(200)
        if (!text.isNullOrEmpty()) vm.addCardAndGenerate(text)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.stop()
    }
}
