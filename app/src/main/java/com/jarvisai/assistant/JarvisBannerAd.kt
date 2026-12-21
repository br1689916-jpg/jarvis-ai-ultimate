package com.jarvisai.assistant

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds

// Google-provided test banner. Replace with the JARVIS production unit after device validation.
private const val JARVIS_TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"

@Composable
fun JarvisBannerAd() {
    val context = LocalContext.current
    var adsInitialized by remember { mutableStateOf(false) }

    LaunchedEffect(context) {
        MobileAds.initialize(context.applicationContext) {
            adsInitialized = true
        }
    }

    if (adsInitialized) {
        val adView = remember(context) {
            AdView(context).apply {
                adUnitId = JARVIS_TEST_BANNER_ID
                setAdSize(AdSize.BANNER)
                loadAd(AdRequest.Builder().build())
            }
        }
        DisposableEffect(adView) {
            onDispose { adView.destroy() }
        }
        AndroidView(
            factory = { adView },
            modifier = Modifier.fillMaxWidth().height(AdSize.BANNER.height.dp)
        )
    }
}
