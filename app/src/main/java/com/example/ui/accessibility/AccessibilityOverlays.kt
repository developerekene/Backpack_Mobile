package com.example.ui.accessibility

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Native Android Text-to-Speech controller matching Web `AccessibilityContext.tsx` TTS API.
 * Uses Android's built-in `TextToSpeech` engine (no browser Web Speech API).
 */
class AndroidTtsController(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var isReady = false

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _statusText = MutableStateFlow("Initializing Android speech engine...")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val result = tts?.setLanguage(Locale.getDefault())
                    isReady = result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED
                    _statusText.value = if (isReady) {
                        "Android Text-to-Speech Ready"
                    } else {
                        "System speech language pack unavailable"
                    }
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }
                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                        }
                    })
                } else {
                    isReady = false
                    _statusText.value = "Android Text-to-Speech unavailable on this device"
                }
            }
        }.onFailure {
            _statusText.value = "Android Text-to-Speech unavailable"
        }
    }

    fun speak(text: String, rate: Float = 1.0f, pitch: Float = 1.0f) {
        val clean = text.trim()
        if (clean.isBlank() || !isReady) return
        runCatching {
            tts?.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
            tts?.setPitch(pitch.coerceIn(0.5f, 1.5f))
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "bp_tts_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }

    fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        isReady = false
    }
}

/**
 * Full-screen clinical eye-strain color filter overlay matching Web `ColorFilterOverlay.tsx`.
 * Non-interactive (all touches pass directly through to the underlying UI).
 */
@Composable
fun ColorFilterOverlay(
    colorFilter: String,
    intensity: Float,
    modifier: Modifier = Modifier
) {
    if (colorFilter == "none" || colorFilter.isBlank()) return
    val baseColor = when (colorFilter) {
        "soft-yellow" -> Color(0xFFFDE68A)
        "warm-sepia" -> Color(0xFFD97706)
        "calm-sage" -> Color(0xFF6EE7B7)
        "high-contrast" -> Color(0xFF1E3A8A)
        "dark-high-contrast" -> Color(0xFF000000)
        else -> return
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(80f)
            .background(baseColor.copy(alpha = intensity.coerceIn(0.08f, 0.55f)))
    )
}

/**
 * Interactive touch-draggable Reading Focus Ruler matching Web `ReadingFocusRuler.tsx`.
 * Dims above and below a clear reading band; user drags the side handle up/down to track lines.
 */
@Composable
fun ReadingFocusRulerOverlay(
    enabled: Boolean,
    heightDp: Int,
    dimAlpha: Float,
    onChangeHeight: (Int) -> Unit,
    onDisable: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!enabled) return
    val density = LocalDensity.current
    var showHeightChips by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .zIndex(85f)
    ) {
        val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val bandHeightPx = with(density) { heightDp.dp.toPx() }
        var centerYPx by remember { mutableFloatStateOf(totalHeightPx * 0.42f) }
        val topCutoffPx = (centerYPx - bandHeightPx / 2f).coerceIn(0f, (totalHeightPx - bandHeightPx).coerceAtLeast(0f))
        val bottomStartPx = (topCutoffPx + bandHeightPx).coerceAtMost(totalHeightPx)
        val bottomHeightPx = (totalHeightPx - bottomStartPx).coerceAtLeast(0f)

        val topCutoffDp = with(density) { topCutoffPx.toDp() }
        val bottomHeightDp = with(density) { bottomHeightPx.toDp() }

        // Top dimmed mask (pass-through)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(topCutoffDp)
                .align(Alignment.TopCenter)
                .background(Color(0xFF020617).copy(alpha = dimAlpha.coerceIn(0.15f, 0.72f)))
        )

        // Focus reading band frame (pass-through except side drag handle)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, topCutoffPx.roundToInt()) }
                .height(heightDp.dp)
                .background(Color(0xFFFCD34D).copy(alpha = 0.08f))
        ) {
            HorizontalDivider(
                thickness = 2.dp,
                color = Color(0xFF6366F1).copy(alpha = 0.75f),
                modifier = Modifier.align(Alignment.TopCenter)
            )
            HorizontalDivider(
                thickness = 2.dp,
                color = Color(0xFF6366F1).copy(alpha = 0.75f),
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            // Touch-draggable handle on the right edge (48dp touch target)
            Surface(
                shape = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp),
                color = Color(0xFF0F172A).copy(alpha = 0.90f),
                border = BorderStroke(1.dp, Color(0xFF6366F1).copy(alpha = 0.7f)),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(width = 48.dp, height = 48.dp)
                    .pointerInput(totalHeightPx, bandHeightPx) {
                        detectVerticalDragGestures { change, dragAmount ->
                            change.consume()
                            centerYPx = (centerYPx + dragAmount).coerceIn(
                                bandHeightPx / 2f,
                                (totalHeightPx - bandHeightPx / 2f).coerceAtLeast(bandHeightPx / 2f)
                            )
                        }
                    }
                    .testTag("reading_ruler_drag_handle")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = "Drag reading ruler",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Bottom dimmed mask (pass-through)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bottomHeightDp)
                .align(Alignment.BottomCenter)
                .background(Color(0xFF020617).copy(alpha = dimAlpha.coerceIn(0.15f, 0.72f)))
        )

        // Quick Floating Ruler Controller Badge (matching Web ReadingFocusRuler.tsx)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF0F172A).copy(alpha = 0.95f),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            shadowElevation = 10.dp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 16.dp, bottom = 84.dp)
                .testTag("reading_ruler_floating_controller")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF34D399))
                )
                Text(
                    text = "Focus Ruler",
                    color = Color(0xFFA5B4FC),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                if (showHeightChips) {
                    listOf(40, 64, 96, 120).forEach { h ->
                        Surface(
                            onClick = { onChangeHeight(h) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (heightDp == h) Color(0xFF4F46E5) else Color(0xFF1E293B),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${h}dp",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = { showHeightChips = !showHeightChips },
                    modifier = Modifier.testTag("reading_ruler_height_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Adjust ruler height",
                        tint = Color(0xFFCBD5E1),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDisable,
                    modifier = Modifier.testTag("reading_ruler_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Turn off focus ruler",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
