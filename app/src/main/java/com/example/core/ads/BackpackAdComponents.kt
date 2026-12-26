package com.example.core.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.AdChoicesView
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Families-policy-compliant AdMob Banner container (`ca-app-pub-5528750606185925/7870410130`).
 * - Always labeled clearly as "AD · Sponsored Advertisement"
 * - Visually separated with border and generous spacing from interactive app UI to prevent accidental taps
 * - Keeps a single stable AndroidView host (never re-parents or constrains AdView to 1x1dp) so the
 *   AdMob AFMA WebView JS bridge cannot be interrupted or corrupted mid-load.
 */
@Composable
fun BackpackBannerAd(
    modifier: Modifier = Modifier,
    adUnitId: String = AdMobManager.AD_UNIT_BANNER
) {
    val isSdkInitialized by AdMobManager.isInitialized.collectAsStateWithLifecycle()
    if (!isSdkInitialized) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isLoaded by remember(adUnitId) { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = if (isLoaded) 10.dp else 0.dp)
    ) {
        val measuredWidthDp = maxWidth.value.toInt()
        if (measuredWidthDp < 100) return@BoxWithConstraints

        val bannerWidthDp = remember(measuredWidthDp) {
            (measuredWidthDp - 24).coerceAtLeast(300)
        }

        val adView = remember(context, adUnitId, bannerWidthDp) {
            AdView(context).apply {
                this.adUnitId = adUnitId
                visibility = View.GONE
                val adaptiveSize = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(
                    context,
                    bannerWidthDp
                )
                setAdSize(adaptiveSize)
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        visibility = View.VISIBLE
                        isLoaded = true
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        visibility = View.GONE
                        isLoaded = false
                    }
                }
            }
        }

        DisposableEffect(adView, lifecycleOwner) {
            isLoaded = false
            adView.visibility = View.GONE
            runCatching {
                adView.loadAd(AdMobManager.buildFamiliesCompliantAdRequest())
            }

            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> runCatching { adView.resume() }
                    Lifecycle.Event.ON_PAUSE -> runCatching { adView.pause() }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)

            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                runCatching {
                    (adView.parent as? ViewGroup)?.removeView(adView)
                    adView.destroy()
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isLoaded) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f) else Color.Transparent,
            border = if (isLoaded) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isLoaded) Modifier.testTag("backpack_admob_banner_container") else Modifier)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isLoaded) 10.dp else 0.dp,
                        vertical = if (isLoaded) 8.dp else 0.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isLoaded) 6.dp else 0.dp)
            ) {
                if (isLoaded) {
                    FamiliesAdHeaderBadge()
                }
                key(adView) {
                    AndroidView(
                        factory = {
                            (adView.parent as? ViewGroup)?.removeView(adView)
                            adView
                        },
                        update = { view ->
                            val targetVisibility = if (isLoaded) View.VISIBLE else View.GONE
                            if (view.visibility != targetVisibility) {
                                view.visibility = targetVisibility
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/**
 * Families-policy-compliant AdMob Native Advanced Ad (`ca-app-pub-5528750606185925/7104123372`).
 * - Strictly separated from app content with an explicit "AD · Sponsored Advertisement" strip
 * - Includes AdChoicesView, advertiser attribution, clear border, and distinct CTA styling
 * - Binds each NativeAd instance exactly once (avoiding repeated setNativeAd AFMA re-registration)
 */
@Composable
fun BackpackNativeAdCard(
    modifier: Modifier = Modifier,
    adUnitId: String = AdMobManager.AD_UNIT_NATIVE_ADVANCED
) {
    val isSdkInitialized by AdMobManager.isInitialized.collectAsStateWithLifecycle()
    if (!isSdkInitialized) return

    val context = LocalContext.current
    var loadedNativeAd by remember(adUnitId) { mutableStateOf<NativeAd?>(null) }

    DisposableEffect(context, adUnitId, isSdkInitialized) {
        var active = true
        val adLoader = AdLoader.Builder(context, adUnitId)
            .forNativeAd { ad ->
                if (!active) {
                    runCatching { ad.destroy() }
                } else {
                    val previous = loadedNativeAd
                    loadedNativeAd = ad
                    if (previous != null && previous !== ad) {
                        runCatching { previous.destroy() }
                    }
                }
            }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(error: LoadAdError) {
                    if (active) loadedNativeAd = null
                }
            })
            .withNativeAdOptions(
                NativeAdOptions.Builder()
                    .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
                    .build()
            )
            .build()

        runCatching {
            adLoader.loadAd(AdMobManager.buildFamiliesCompliantAdRequest())
        }

        onDispose {
            active = false
            val current = loadedNativeAd
            loadedNativeAd = null
            runCatching { current?.destroy() }
        }
    }

    val ad = loadedNativeAd ?: return

    val surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
    val headlineColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val ctaBgColor = MaterialTheme.colorScheme.primary.toArgb()
    val ctaTextColor = MaterialTheme.colorScheme.onPrimary.toArgb()

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = surfaceColor,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("backpack_admob_native_container")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FamiliesAdHeaderBadge(subtitle = "Sponsored Advertisement · Separate from Backpack content")

            AndroidView(
                factory = { ctx ->
                    buildProgrammaticNativeAdView(
                        context = ctx,
                        headlineColor = headlineColor,
                        bodyColor = bodyColor,
                        ctaBgColor = ctaBgColor,
                        ctaTextColor = ctaTextColor
                    )
                },
                update = { view ->
                    if (view.tag !== ad) {
                        bindNativeAdToView(view, ad)
                        view.tag = ad
                    }
                },
                onRelease = { view ->
                    view.tag = null
                    runCatching { view.destroy() }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun FamiliesAdHeaderBadge(
    subtitle: String = "Sponsored Advertisement",
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .background(
                    color = Color(0xFFD97706),
                    shape = RoundedCornerShape(4.dp)
                )
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = "AD",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp
            )
        }
        Text(
            text = subtitle,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun dpToPx(context: Context, dp: Int): Int =
    TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        dp.toFloat(),
        context.resources.displayMetrics
    ).toInt()

private fun buildProgrammaticNativeAdView(
    context: Context,
    headlineColor: Int,
    bodyColor: Int,
    ctaBgColor: Int,
    ctaTextColor: Int
): NativeAdView {
    val adView = NativeAdView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    // Header row: icon + headline/advertiser + AdChoices
    val headerRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    val iconView = ImageView(context).apply {
        val size = dpToPx(context, 44)
        layoutParams = LinearLayout.LayoutParams(size, size).apply {
            marginEnd = dpToPx(context, 10)
        }
        scaleType = ImageView.ScaleType.CENTER_CROP
        contentDescription = "Advertiser icon"
    }

    val titleColumn = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    val headlineView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(headlineColor)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }

    val advertiserView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(bodyColor)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    val adChoicesView = AdChoicesView(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = dpToPx(context, 6)
        }
    }

    titleColumn.addView(headlineView)
    titleColumn.addView(advertiserView)
    headerRow.addView(iconView)
    headerRow.addView(titleColumn)
    headerRow.addView(adChoicesView)

    val mediaView = MediaView(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dpToPx(context, 160)
        ).apply {
            topMargin = dpToPx(context, 10)
        }
    }

    val bodyView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(bodyColor)
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dpToPx(context, 8)
        }
    }

    val ctaButton = Button(context).apply {
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(ctaTextColor)
        minHeight = dpToPx(context, 48)
        background = GradientDrawable().apply {
            setColor(ctaBgColor)
            cornerRadius = dpToPx(context, 10).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dpToPx(context, 10)
        }
    }

    root.addView(headerRow)
    root.addView(mediaView)
    root.addView(bodyView)
    root.addView(ctaButton)
    adView.addView(root)

    adView.iconView = iconView
    adView.headlineView = headlineView
    adView.advertiserView = advertiserView
    adView.adChoicesView = adChoicesView
    adView.mediaView = mediaView
    adView.bodyView = bodyView
    adView.callToActionView = ctaButton

    return adView
}

private fun bindNativeAdToView(adView: NativeAdView, nativeAd: NativeAd) {
    (adView.headlineView as? TextView)?.text = nativeAd.headline.orEmpty()

    val advertiser = nativeAd.advertiser
    (adView.advertiserView as? TextView)?.apply {
        if (advertiser.isNullOrBlank()) {
            visibility = View.GONE
        } else {
            visibility = View.VISIBLE
            text = "Sponsored by $advertiser"
        }
    }

    val icon = nativeAd.icon
    (adView.iconView as? ImageView)?.apply {
        if (icon == null) {
            visibility = View.GONE
        } else {
            visibility = View.VISIBLE
            setImageDrawable(icon.drawable)
        }
    }

    val body = nativeAd.body
    (adView.bodyView as? TextView)?.apply {
        if (body.isNullOrBlank()) {
            visibility = View.GONE
        } else {
            visibility = View.VISIBLE
            text = body
        }
    }

    val mediaContent = nativeAd.mediaContent
    adView.mediaView?.apply {
        if (mediaContent != null && (mediaContent.hasVideoContent() || mediaContent.mainImage != null)) {
            visibility = View.VISIBLE
            setMediaContent(mediaContent)
        } else {
            visibility = View.GONE
        }
    }

    val cta = nativeAd.callToAction
    (adView.callToActionView as? Button)?.apply {
        if (cta.isNullOrBlank()) {
            visibility = View.GONE
        } else {
            visibility = View.VISIBLE
            text = cta
        }
    }

    adView.setNativeAd(nativeAd)
}
