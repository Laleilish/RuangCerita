package com.ruangcerita

import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.res.ResourcesCompat
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import kotlinx.coroutines.delay

@Composable
internal fun LaunchIntro(onFinished: () -> Unit) {
    val context = LocalContext.current
    val fonts = remember(context) {
        mapOf(
            "Instrument Sans-SemiBold" to R.font.instrument_sans,
            "Source Serif 4-SemiBold" to R.font.source_serif,
        ).mapValues { (_, id) -> Typeface.create(ResourcesCompat.getFont(context, id), 600, false) }
    }
    val result = rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.ruang_cerita_pembuka))
    val composition = result.value
    val playback = animateLottieCompositionAsState(composition, iterations = 1)
    val finish = rememberUpdatedState(onFinished)
    val ended = playback.isAtEnd && playback.progress >= 1f
    BackHandler { finish.value() }
    LaunchedEffect(result.isFailure, ended) {
        if (result.isFailure || ended) finish.value()
    }
    LaunchedEffect(Unit) {
        delay(3_000)
        finish.value()
    }
    Box(Modifier.fillMaxSize().background(Pine)) {
        LottieAnimation(
            composition = composition,
            progress = { playback.progress },
            modifier = Modifier.fillMaxSize(),
            alignment = Alignment.Center,
            contentScale = ContentScale.Fit,
            fontMap = fonts,
        )
    }
}
