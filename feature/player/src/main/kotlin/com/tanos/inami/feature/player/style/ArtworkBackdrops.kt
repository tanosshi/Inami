package com.tanos.inami.feature.player.style

// Fluid background adapted from LastWave (GPL-3.0); mesh and pre-blurred backdrops adapted from
// BitChord (GPL-3.0). Both projects share Inami's licence.

import android.content.Context
import android.graphics.Bitmap
import com.tanos.inami.designsystem.InamiMotion
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.tanos.inami.common.onMemoryPressure
import com.tanos.inami.designsystem.artworkBlur
import com.tanos.inami.model.DEFAULT_BLUR_PERCENT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

internal suspend fun loadArtworkBitmap(context: android.content.Context, uri: String, sizePx: Int): Bitmap? =
    runCatching {
        val request = ImageRequest.Builder(context)
            .data(uri)
            .size(sizePx)
            .allowHardware(false)
            .build()
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }.getOrNull()

private const val FLUID_AGSL = """
    uniform shader curArt;
    uniform shader prevArt;
    uniform float2 curArtSize;
    uniform float2 prevArtSize;
    uniform float fade;

    uniform float4 sides;
    uniform float4 angles;
    uniform float2 centre0;
    uniform float2 centre1;
    uniform float2 centre2;
    uniform float2 centre3;

    uniform float2 twistA;
    uniform float2 twistB;
    uniform float twistRadius;
    uniform float twistAngle;

    uniform float saturation;
    uniform float brightness;
    uniform float contrast;

    float2 twist(float2 coord, float2 offset, float radius, float angle) {
        float2 d = coord - offset;
        float dist = length(d);
        if (dist < radius) {
            float ratio = (radius - dist) / radius;
            float a = ratio * ratio * angle;
            float s = sin(a);
            float c = cos(a);
            d = float2(d.x * c - d.y * s, d.x * s + d.y * c);
        }
        return d + offset;
    }

    float2 localOf(float2 p, float2 centre, float angle, float side) {
        float2 d = p - centre;
        float c = cos(-angle);
        float s = sin(-angle);
        return float2(d.x * c - d.y * s, d.x * s + d.y * c) / side + 0.5;
    }

    bool covers(float2 uv) {
        return uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0;
    }

    half4 main(float2 fragCoord) {
        float2 p = twist(fragCoord, twistA, twistRadius, twistAngle);
        p = twist(p, twistB, twistRadius, -twistAngle);

        float2 uv = clamp(localOf(p, centre0, angles.x, sides.x), 0.0, 1.0);
        float2 u1 = localOf(p, centre1, angles.y, sides.y);
        float2 u2 = localOf(p, centre2, angles.z, sides.z);
        float2 u3 = localOf(p, centre3, angles.w, sides.w);
        if (covers(u1)) uv = u1;
        if (covers(u2)) uv = u2;
        if (covers(u3)) uv = u3;

        float3 cur = float3(curArt.eval(uv * curArtSize).rgb);
        float3 prv = float3(prevArt.eval(uv * prevArtSize).rgb);
        float3 c = mix(prv, cur, fade);

        float mid = (c.r + c.g + c.b) / 3.0;
        c = float3(mid) + (c - float3(mid)) * saturation;
        c *= brightness;
        c = c * (1.0 + contrast) - float3(0.5 * contrast);
        return half4(half3(clamp(c, 0.0, 1.0)), 1.0);
    }
"""

private data class FluidCopy(val centreX: Float, val centreY: Float, val side: Float, val angle: Float)

private fun fluidCopies(width: Float, height: Float, seconds: Float, seed: Int): List<FluidCopy> {
    val longest = maxOf(width, height)
    val t = seconds * FlowSpeed
    val cx = width / 2f
    val cy = height / 2f
    fun orbit(rate: Float, radius: Float, phase: Float): Pair<Float, Float> {
        val a = rate * t + phase
        return cx + width * radius * cos(a) to cy + width * radius * sin(a)
    }
    val (x3, y3) = orbit(OrbitRateMid, OrbitRadiusMid, startPhase(seed, 4))
    val (x4, y4) = orbit(OrbitRateSmall, OrbitRadiusSmall, startPhase(seed, 5))
    return listOf(
        FluidCopy(cx, cy, longest * sqrt(2f), startPhase(seed, 0) + Rotation[0] * t),
        FluidCopy(width / 2.5f, height / 2.5f, longest * 0.8f, startPhase(seed, 1) + Rotation[1] * t),
        FluidCopy(x3, y3, longest * 0.5f, startPhase(seed, 2) + Rotation[2] * t),
        FluidCopy(x4, y4, longest * 0.25f, startPhase(seed, 3) + Rotation[3] * t),
    )
}

private fun startPhase(seed: Int, index: Int): Float = (((seed ushr (index * 5)) and 0x1F) / 32f) * TwoPi

private fun fluidBlurSigma(width: Float, height: Float, extraBlur: Boolean): Float =
    (minOf(width, height) * (if (extraBlur) 0.50f else BlurFraction)).coerceIn(
        if (extraBlur) 280f else BlurSigmaMin,
        if (extraBlur) 720f else BlurSigmaMax,
    )

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AgslFluidRenderer {
    private val shader = RuntimeShader(FLUID_AGSL)
    private val paint = Paint()
    private var currentSource: Bitmap? = null
    private var currentShader: BitmapShader? = null
    private var previousSource: Bitmap? = null
    private var previousShader: BitmapShader? = null

    private fun currentShaderFor(bitmap: Bitmap): BitmapShader =
        currentShader?.takeIf { currentSource === bitmap }
            ?: BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { currentSource = bitmap; currentShader = it }

    private fun previousShaderFor(bitmap: Bitmap): BitmapShader =
        previousShader?.takeIf { previousSource === bitmap }
            ?: BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { previousSource = bitmap; previousShader = it }

    fun render(
        canvas: android.graphics.Canvas,
        width: Float,
        height: Float,
        seconds: Float,
        seed: Int,
        current: Bitmap,
        previous: Bitmap,
        fade: Float,
        extraBlur: Boolean,
    ) {
        val copies = fluidCopies(width, height, seconds, seed)
        shader.setInputShader("curArt", currentShaderFor(current))
        shader.setInputShader("prevArt", previousShaderFor(previous))
        shader.setFloatUniform("curArtSize", current.width.toFloat(), current.height.toFloat())
        shader.setFloatUniform("prevArtSize", previous.width.toFloat(), previous.height.toFloat())
        shader.setFloatUniform("fade", fade)
        shader.setFloatUniform("sides", copies[0].side, copies[1].side, copies[2].side, copies[3].side)
        shader.setFloatUniform("angles", copies[0].angle, copies[1].angle, copies[2].angle, copies[3].angle)
        shader.setFloatUniform("centre0", copies[0].centreX, copies[0].centreY)
        shader.setFloatUniform("centre1", copies[1].centreX, copies[1].centreY)
        shader.setFloatUniform("centre2", copies[2].centreX, copies[2].centreY)
        shader.setFloatUniform("centre3", copies[3].centreX, copies[3].centreY)
        shader.setFloatUniform("twistA", width * 0.25f, height)
        shader.setFloatUniform("twistB", width * 0.75f, 0f)
        shader.setFloatUniform("twistRadius", (maxOf(width, height) + minOf(width, height)) / 2f)
        shader.setFloatUniform("twistAngle", TwistAngle)
        shader.setFloatUniform("saturation", FluidSaturation)
        shader.setFloatUniform("brightness", if (extraBlur) 0.42f else FluidBrightness)
        shader.setFloatUniform("contrast", FluidContrast)
        paint.shader = shader
        canvas.drawRect(0f, 0f, width, height, paint)
    }
}

@Composable
internal fun isFluidSupported(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    val view = LocalView.current
    if (view.isInEditMode || !view.isHardwareAccelerated) return false
    val context = LocalContext.current
    val lowRam = remember(context) {
        runCatching { context.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice }.getOrNull()
    }
    return lowRam != true
}

@Composable
internal fun FluidArtworkBackground(
    artworkUri: String?,
    modifier: Modifier = Modifier,
    extraBlur: Boolean = false,
    animate: Boolean = true,
    running: Boolean = true,
    blurScale: Float = 1f,
    fallback: @Composable () -> Unit,
) {
    if (!animate || !isFluidSupported() || artworkUri == null) {
        Box(modifier) { fallback() }
        return
    }
    val context = LocalContext.current
    var current by remember { mutableStateOf<Bitmap?>(null) }
    var previous by remember { mutableStateOf<Bitmap?>(null) }
    val crossfade = remember { Animatable(1f) }
    val appear = remember { Animatable(0f) }
    val seed = remember { Random.nextInt() }
    val renderer = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { AgslFluidRenderer() }.getOrNull() else null
    }

    LaunchedEffect(artworkUri) {
        val bitmap = withContext(Dispatchers.IO) { loadArtworkBitmap(context, artworkUri, FluidTexturePx) } ?: return@LaunchedEffect
        val showing = current
        current = bitmap
        if (showing != null && showing !== bitmap) {
            previous = showing
            crossfade.snapTo(0f)
            crossfade.animateTo(1f, tween(FluidCrossfadeMs))
            previous = null
        }
    }
    LaunchedEffect(current != null) {
        if (current != null) appear.animateTo(1f, tween(FluidAppearMs))
    }

    val flowing = running && InamiMotion.current.decorative
    val rate = remember { Animatable(if (flowing) 1f else 0f) }
    LaunchedEffect(flowing) {
        rate.animateTo(if (flowing) 1f else 0f, tween(if (flowing) FluidResumeMs else FluidSettleMs, easing = FastOutSlowInEasing))
    }
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(rate) {
        snapshotFlow { rate.value > 0f }.distinctUntilChanged().collectLatest { moving ->
            if (!moving) return@collectLatest
            var last = withFrameNanos { it }
            while (true) {
                delay(FrameDelayMs)
                withFrameNanos { now ->
                    seconds += ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f) * rate.value
                    last = now
                }
            }
        }
    }

    // Rendered and blurred at 1/FluidDownscale, then upscaled; heavily blurred, so it looks the same.
    val fluidLayer = rememberGraphicsLayer()
    Box(modifier) {
        if (appear.value < 1f || current == null) fallback()
        if (current != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = appear.value }
                    .drawWithCache {
                        val small = IntSize(
                            ceil(size.width / FluidDownscale).toInt().coerceAtLeast(1),
                            ceil(size.height / FluidDownscale).toInt().coerceAtLeast(1),
                        )
                        val radius = fluidBlurSigma(size.width, size.height, extraBlur) * blurScale / FluidDownscale
                        fluidLayer.renderEffect = runCatching {
                            RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect()
                        }.getOrNull()
                        val upscaleX = size.width / small.width
                        val upscaleY = size.height / small.height
                        onDrawBehind {
                            val cur = current ?: return@onDrawBehind
                            val prv = previous ?: cur
                            val t = seconds
                            val fade = crossfade.value
                            fluidLayer.record(small) {
                                val w = small.width.toFloat()
                                val h = small.height.toFloat()
                                if (renderer != null) {
                                    drawIntoCanvas { canvas ->
                                        renderer.render(canvas.nativeCanvas, w, h, t, seed, cur, prv, fade, extraBlur)
                                    }
                                } else {
                                    val image = cur.asImageBitmap()
                                    fluidCopies(w, h, t, seed).forEach { copy ->
                                        rotate(Math.toDegrees(copy.angle.toDouble()).toFloat(), Offset(copy.centreX, copy.centreY)) {
                                            drawImage(
                                                image = image,
                                                dstOffset = IntOffset((copy.centreX - copy.side / 2f).toInt(), (copy.centreY - copy.side / 2f).toInt()),
                                                dstSize = IntSize(copy.side.toInt(), copy.side.toInt()),
                                            )
                                        }
                                    }
                                }
                            }
                            scale(upscaleX, upscaleY, pivot = Offset.Zero) { drawLayer(fluidLayer) }
                        }
                    },
            )
        }
    }
}

@Composable
internal fun AmbientArtworkFallback(artworkUri: String?, colors: BackdropColors, extraBlur: Boolean, blurPercent: Int = DEFAULT_BLUR_PERCENT) {
    val image = rememberFullArtworkBlurImage(artworkUri, blurPercent)
    Box(Modifier.fillMaxSize().background(FallbackBackdrop)) {
        image?.let { bitmap ->
            Image(
                painter = remember(bitmap) { BitmapPainter(bitmap) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = 1.35f
                    scaleY = 1.35f
                    alpha = 0.9f
                }.artworkBlur(if (extraBlur) 36.dp else 20.dp),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val longest = maxOf(size.width, size.height)
            drawRect(Color.Black.copy(alpha = 0.52f))
            glow(colors.accent, 0.58f, 0.22f, Offset(size.width * 0.25f, size.height * 0.20f), longest * 0.85f)
            glow(colors.edges[1], 0.52f, 0.20f, Offset(size.width * 0.88f, size.height * 0.65f), longest * 0.78f)
            glow(colors.edges[0], 0.42f, 0.14f, Offset(size.width * 0.15f, size.height * 0.82f), longest * 0.70f)
        }
    }
}

private fun DrawScope.glow(color: Color, inner: Float, mid: Float, center: Offset, radius: Float) {
    drawRect(
        Brush.radialGradient(
            0f to color.copy(alpha = inner),
            0.5f to color.copy(alpha = mid),
            1f to Color.Transparent,
            center = center,
            radius = radius,
        ),
    )
}

@Immutable
internal class ArtworkMesh(val image: ImageBitmap)

private val meshCache = object : LinkedHashMap<String, ArtworkMesh>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtworkMesh>) = size > MeshCacheEntries
}

private val fullBlurCache = object : LinkedHashMap<String, ImageBitmap>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>) = size > 8
}

private val liveBlurCache = object : LinkedHashMap<String, ImageBitmap>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>) = size > LiveBlurCacheEntries
}

private var backdropTrimRegistered = false

/** Both caches are only touched on the main thread, which is also where trim callbacks arrive. */
private fun releaseBackdropCachesUnderPressure(context: Context) {
    if (backdropTrimRegistered) return
    backdropTrimRegistered = true
    context.onMemoryPressure {
        meshCache.clear()
        fullBlurCache.clear()
        liveBlurCache.clear()
    }
}

@Composable
internal fun rememberArtworkMesh(artworkUri: String?): ArtworkMesh? {
    val context = LocalContext.current
    val held = remember { mutableStateOf<ArtworkMesh?>(null) }
    var mesh by remember(artworkUri) { mutableStateOf(artworkUri?.let(meshCache::get) ?: held.value) }
    LaunchedEffect(mesh) { held.value = mesh }
    LaunchedEffect(artworkUri) {
        releaseBackdropCachesUnderPressure(context)
        val uri = artworkUri ?: return@LaunchedEffect
        if (meshCache[uri] != null) return@LaunchedEffect
        val bitmap = withContext(Dispatchers.IO) { loadArtworkBitmap(context, uri, MeshPx) } ?: return@LaunchedEffect
        val found = withContext(Dispatchers.Default) { meshOf(bitmap, uri.hashCode()) } ?: return@LaunchedEffect
        meshCache[uri] = found
        mesh = found
    }
    return mesh
}

@Composable
internal fun rememberFullArtworkBlurImage(artworkUri: String?, blurPercent: Int = DEFAULT_BLUR_PERCENT): ImageBitmap? {
    val context = LocalContext.current
    val key = artworkUri?.let { "$it#$blurPercent" }
    // Keyed on the artwork only, so a new strength keeps the current image up until its own blur is ready.
    var image by remember(artworkUri) { mutableStateOf(key?.let(fullBlurCache::get)) }
    LaunchedEffect(artworkUri, blurPercent) {
        releaseBackdropCachesUnderPressure(context)
        val uri = artworkUri ?: return@LaunchedEffect
        val cacheKey = key ?: return@LaunchedEffect
        fullBlurCache[cacheKey]?.let {
            image = it
            return@LaunchedEffect
        }
        val bitmap = withContext(Dispatchers.IO) { loadArtworkBitmap(context, uri, FullBlurSourcePx) } ?: return@LaunchedEffect
        val blurred = withContext(Dispatchers.Default) { bitmap.boxBlurred(FullBlurPasses, fullBlurRadiusFraction(blurPercent)) }
        fullBlurCache[cacheKey] = blurred
        image = blurred
    }
    return image
}

/** The cover at [LiveBlurSourcePx], left sharp: Compose's progressive blur softens it at draw time. */
@Composable
internal fun rememberArtworkForProgressiveBlur(artworkUri: String?): ImageBitmap? {
    val context = LocalContext.current
    var image by remember(artworkUri) { mutableStateOf(artworkUri?.let(liveBlurCache::get)) }
    LaunchedEffect(artworkUri) {
        releaseBackdropCachesUnderPressure(context)
        val uri = artworkUri ?: return@LaunchedEffect
        liveBlurCache[uri]?.let {
            image = it
            return@LaunchedEffect
        }
        val bitmap = withContext(Dispatchers.IO) { loadArtworkBitmap(context, uri, LiveBlurSourcePx) } ?: return@LaunchedEffect
        val loaded = bitmap.asImageBitmap()
        liveBlurCache[uri] = loaded
        image = loaded
    }
    return image
}

@Composable
internal fun ArtworkMeshBackdrop(mesh: ArtworkMesh?, seam: Dp, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(mesh) }
    var incoming by remember { mutableStateOf<ArtworkMesh?>(null) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(mesh) {
        val next = mesh ?: return@LaunchedEffect
        incoming?.let { shown = it }
        incoming = null
        val current = shown
        if (next === current) return@LaunchedEffect
        if (current == null) {
            shown = next
            return@LaunchedEffect
        }
        incoming = next
        fade.snapTo(0f)
        fade.animateTo(1f, tween(MeshFadeMs, easing = FastOutSlowInEasing))
        shown = next
        incoming = null
    }
    Canvas(
        modifier
            .fillMaxSize()
            .background(FallbackBackdrop)
            .artworkBlur(32.dp),
    ) {
        val seamY = seam.toPx().coerceIn(0f, size.height)
        shown?.let { drawMesh(it, seamY, 1f) }
        incoming?.let { drawMesh(it, seamY, fade.value) }
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.06f), Color.Black.copy(alpha = 0.30f))))
    }
}

@Composable
internal fun FullArtworkBlurBackdrop(image: ImageBitmap?, modifier: Modifier = Modifier) {
    val imageAlpha by animateFloatAsState(
        targetValue = if (image != null) 1f else 0f,
        animationSpec = InamiMotion.current.effects(),
        label = "fullBlurAlpha",
    )
    Box(modifier.fillMaxSize().background(FallbackBackdrop)) {
        image?.let { bitmap ->
            Image(
                painter = remember(bitmap) { BitmapPainter(bitmap) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = imageAlpha },
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.34f),
                    0.55f to Color.Black.copy(alpha = 0.48f),
                    1f to Color.Black.copy(alpha = 0.64f),
                ),
            )
        }
    }
}

private fun DrawScope.drawMesh(mesh: ArtworkMesh, seamY: Float, alpha: Float) {
    if (alpha <= 0.001f) return
    val image = mesh.image
    val width = size.width.roundToInt()
    if (seamY > 0.5f) {
        drawImage(
            image = image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(image.width, 1),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(width, seamY.roundToInt()),
            alpha = alpha,
            filterQuality = FilterQuality.Low,
        )
    }
    drawImage(
        image = image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset(0, seamY.roundToInt()),
        dstSize = IntSize(width, (size.height - seamY).roundToInt().coerceAtLeast(1)),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}

private fun Bitmap.boxBlurred(passes: Int, radiusFraction: Float): ImageBitmap {
    val w = width
    val h = height
    if (w < 2 || h < 2) return asImageBitmap()
    var source = IntArray(w * h).also { getPixels(it, 0, w, 0, 0, w, h) }
    val target = IntArray(source.size)
    val radius = (minOf(w, h) * radiusFraction).toInt().coerceAtLeast(2)
    repeat(passes) {
        boxBlurPass(source, target, w, h, radius, horizontal = true)
        boxBlurPass(target, source, w, h, radius, horizontal = false)
    }
    return Bitmap.createBitmap(source, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun boxBlurPass(source: IntArray, target: IntArray, width: Int, height: Int, radius: Int, horizontal: Boolean) {
    val major = if (horizontal) width else height
    val minor = if (horizontal) height else width
    val window = radius * 2 + 1
    repeat(minor) { fixed ->
        fun pixel(at: Int): Int {
            val position = at.coerceIn(0, major - 1)
            return if (horizontal) source[fixed * width + position] else source[position * width + fixed]
        }
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val color = pixel(offset)
            red += color shr 16 and 0xFF
            green += color shr 8 and 0xFF
            blue += color and 0xFF
        }
        repeat(major) { moving ->
            val index = if (horizontal) fixed * width + moving else moving * width + fixed
            target[index] = argb(red / window, green / window, blue / window)
            val leaving = pixel(moving - radius)
            val entering = pixel(moving + radius + 1)
            red += (entering shr 16 and 0xFF) - (leaving shr 16 and 0xFF)
            green += (entering shr 8 and 0xFF) - (leaving shr 8 and 0xFF)
            blue += (entering and 0xFF) - (leaving and 0xFF)
        }
    }
}

private fun meshOf(source: Bitmap, seed: Int): ArtworkMesh? {
    val width = source.width
    val height = source.height
    if (width < 1 || height < 1) return null
    val cols = MeshGrid.coerceAtMost(width)
    val rows = MeshGrid.coerceAtMost(height)
    val cells = rows * cols
    val red = LongArray(cells)
    val green = LongArray(cells)
    val blue = LongArray(cells)
    val count = IntArray(cells)
    val line = IntArray(width)
    for (y in 0 until height) {
        source.getPixels(line, 0, width, 0, y, width, 1)
        val rowBase = ((height - 1 - y) * rows / height) * cols
        for (x in 0 until width) {
            val cell = rowBase + x * cols / width
            val pixel = line[x]
            red[cell] += (pixel shr 16) and 0xFF
            green[cell] += (pixel shr 8) and 0xFF
            blue[cell] += pixel and 0xFF
            count[cell]++
        }
    }
    val grid = IntArray(cells) { cell ->
        val n = count[cell].coerceAtLeast(1)
        argb((red[cell] / n).toInt(), (green[cell] / n).toInt(), (blue[cell] / n).toInt()).lifted()
    }
    val texels = grid.rotatedBelowSeam(cols, rows, seed).resampled(cols, rows, MeshTex)
    return ArtworkMesh(Bitmap.createBitmap(texels, MeshTex, MeshTex, Bitmap.Config.ARGB_8888).asImageBitmap())
}

private fun IntArray.rotatedBelowSeam(cols: Int, rows: Int, seed: Int): IntArray {
    if (rows <= 1) return this
    val random = Random(seed)
    val mirror = random.nextBoolean()
    val shift = random.nextInt(cols)
    val out = copyOf()
    for (row in 1 until rows) {
        val base = row * cols
        for (x in 0 until cols) {
            val src = if (mirror) cols - 1 - x else x
            out[base + x] = this[base + (src + shift) % cols]
        }
    }
    return out
}

private fun IntArray.resampled(cols: Int, rows: Int, size: Int): IntArray {
    val out = IntArray(size * size)
    for (ty in 0 until size) {
        val fy = (ty + 0.5f) / size * rows - 0.5f
        val y0 = floor(fy).toInt().coerceIn(0, rows - 1)
        val y1 = (y0 + 1).coerceAtMost(rows - 1)
        val wy = smoothstep(fy - y0)
        for (tx in 0 until size) {
            val fx = (tx + 0.5f) / size * cols - 0.5f
            val x0 = floor(fx).toInt().coerceIn(0, cols - 1)
            val x1 = (x0 + 1).coerceAtMost(cols - 1)
            val wx = smoothstep(fx - x0)
            val top = lerpArgb(this[y0 * cols + x0], this[y0 * cols + x1], wx)
            val bottom = lerpArgb(this[y1 * cols + x0], this[y1 * cols + x1], wx)
            out[ty * size + tx] = lerpArgb(top, bottom, wy)
        }
    }
    return out
}

private fun smoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun lerpArgb(from: Int, to: Int, t: Float): Int {
    if (t <= 0f) return from
    if (t >= 1f) return to
    fun channel(shift: Int): Int {
        val a = (from shr shift) and 0xFF
        val b = (to shr shift) and 0xFF
        return (a + ((b - a) * t)).roundToInt().coerceIn(0, 255)
    }
    return argb(channel(16), channel(8), channel(0))
}

private fun argb(red: Int, green: Int, blue: Int): Int = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

private fun Int.lifted(): Int {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(this, it) }
    hsl[1] = (hsl[1] * MeshVibrance).coerceAtMost(1f)
    hsl[2] = hsl[2].coerceAtLeast(MeshFloor)
    return ColorUtils.HSLToColor(hsl)
}

internal val FallbackBackdrop = Color(0xFF121212)

private const val TwoPi = 6.2831855f
private val Rotation = floatArrayOf(0.06f, -0.12f, 0.06f, -0.08f)
private const val OrbitRadiusMid = 0.25f
private const val OrbitRadiusSmall = 0.10f
private const val OrbitRateMid = 0.045f
private const val OrbitRateSmall = 0.09f
private const val FlowSpeed = 2.5f
private const val FluidSaturation = 1.9f
private const val FluidBrightness = 0.52f
private const val FluidContrast = 0.3f
private const val TwistAngle = 1.6f
private const val BlurFraction = 0.18f
private const val BlurSigmaMin = 80f
private const val BlurSigmaMax = 360f
private const val FluidTexturePx = 256
private const val FluidCrossfadeMs = 1400
private const val FluidAppearMs = 800
// 25 ms plus the next vsync gives ~30 fps at 60, 90 and 120 Hz.
private const val FrameDelayMs = 25L
private const val FluidDownscale = 8f
private const val FluidSettleMs = 1600
private const val FluidResumeMs = 900
private const val MeshCacheEntries = 64
private const val MeshPx = 120
private const val MeshGrid = 6
private const val MeshTex = 32
private const val MeshFadeMs = 900
private const val MeshVibrance = 1.12f
private const val MeshFloor = 0.045f
private const val FullBlurSourcePx = 128
private const val FullBlurPasses = 3
private const val LiveBlurSourcePx = 720
private const val LiveBlurCacheEntries = 4

/** Box blur radius against the artwork's short side; the default strength gives the original 1/12. */
private fun fullBlurRadiusFraction(blurPercent: Int): Float = 0.025f + 0.1f * blurPercent.coerceIn(0, 100) / 100f

/** Fluid blur against its default; the default strength is 1. */
internal fun fluidBlurScale(blurPercent: Int): Float = 0.4f + blurPercent.coerceIn(0, 100) / 100f
