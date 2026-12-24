package com.tanos.inami.feature.widget.lab

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.SizeF
import android.view.PixelCopy
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.tanos.inami.common.withAppLanguage
import com.tanos.inami.feature.widget.di.widgetEntryPoint
import com.tanos.inami.feature.widget.glance.WidgetReceivers
import com.tanos.inami.feature.widget.glance.ui.SampleSnapshot
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.model.WidgetStyle
import com.tanos.inami.feature.widget.render.FitIssue
import com.tanos.inami.feature.widget.render.WidgetFitAudit
import com.tanos.inami.feature.widget.render.WidgetSizeCase
import com.tanos.inami.feature.widget.render.WidgetSizeMatrix
import com.tanos.inami.feature.widget.studio.StylePreviewWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

class WidgetLabActivity : ComponentActivity() {

    private lateinit var summary: TextView
    private lateinit var sheets: LinearLayout
    private lateinit var stage: FrameLayout

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        summary = TextView(this).apply { setPadding(32, 48, 32, 16) }
        sheets = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // Each case is shown on this stage and captured with PixelCopy, so captures carry the hardware
        stage = FrameLayout(this).apply {
            setBackgroundColor(SHEET_BACKGROUND)
            pivotX = 0f
            pivotY = 0f
        }
        setContentView(FrameLayout(this).apply {
            addView(ScrollView(context).apply {
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(summary)
                    addView(sheets)
                })
            })
            addView(stage, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        })
        if (savedInstanceState != null) return
        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_PREVIEW
        val families = intent.getStringExtra(EXTRA_FAMILY)?.takeIf { it != "ALL" }?.let { listOf(WidgetFamily.valueOf(it)) } ?: WidgetFamily.entries
        val night = intent.getBooleanExtra(EXTRA_NIGHT, false)
        val fontScale = intent.getFloatExtra(EXTRA_FONT_SCALE, 1f)
        val variant = "${if (night) "dark" else "light"}-font${fontScale}"
        lifecycleScope.launch {
            logInstalled()
            var failures = 0
            var warnings = 0
            var cases = 0
            for (family in families) {
                val results = if (mode == MODE_BOUND) runBound(family) else runPreview(family, labContext(night, fontScale))
                results.forEach { result ->
                    cases++
                    result.issues.forEach { issue ->
                        if (issue.failure) failures++ else warnings++
                        if (issue.failure || intent.getBooleanExtra(EXTRA_WARNINGS, false)) {
                            Log.i(TAG, "$issue | ${result.style.displayName()} @${result.case.label} $variant $mode")
                        }
                    }
                }
                val sheet = sheet(results, family)
                val file = File(getExternalFilesDir("widget-lab"), "sheet-${family.name.lowercase()}-$mode-$variant.png")
                withContext(Dispatchers.IO) { file.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                sheets.addView(ImageView(this@WidgetLabActivity).apply {
                    adjustViewBounds = true
                    setImageBitmap(sheet)
                })
                Log.i(TAG, "SHEET ${file.absolutePath}")
            }
            stage.visibility = View.GONE
            val done = "DONE mode=$mode $variant cases=$cases fail=$failures warn=$warnings"
            summary.text = done
            Log.i(TAG, done)
        }
    }

    private suspend fun runPreview(family: WidgetFamily, context: Context): List<CaseResult> {
        val artwork = widgetEntryPoint().artwork()
        val density = context.resources.displayMetrics.density
        return WidgetPresets.all.filter { it.layout.family == family }.flatMap { style ->
            WidgetSizeMatrix.sizesFor(family).map { case ->
                val views = runCatching {
                    withContext(Dispatchers.Default) { StylePreviewWidget(style, SampleSnapshot, artwork).render(context, case.size) }
                }
                views.fold(
                    onSuccess = { remote -> stageAndAudit(style, case, density) { parent -> remote.apply(context, parent) } },
                    onFailure = { CaseResult(style, case, listOf(FitIssue(true, "render threw ${it::class.simpleName}: ${it.message}")), null) },
                )
            }
        }
    }

    private suspend fun runBound(family: WidgetFamily): List<CaseResult> {
        val entryPoint = widgetEntryPoint()
        val repository = entryPoint.repository()
        val engine = entryPoint.engine()
        val manager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, WidgetReceivers.byFamily.getValue(family))
        val density = resources.displayMetrics.density
        val host = LabHost(applicationContext)
        val trashBefore = repository.snapshot().trash.map { it.style.id }.toSet()
        val ids = mutableListOf<Int>()
        host.deleteHost()
        host.startListening()
        try {
            return WidgetPresets.all.filter { it.layout.family == family }.flatMap { style ->
                val id = host.allocateAppWidgetId()
                ids += id
                if (!manager.bindAppWidgetIdIfAllowed(id, provider)) {
                    val issue = FitIssue(true, "bind refused: run adb shell appwidget grantbind --package $packageName")
                    return@flatMap listOf(CaseResult(style, WidgetSizeMatrix.sizesFor(family).first(), listOf(issue), null))
                }
                repository.setInstanceStyle(id, style)
                engine.onWidgetsChanged()
                val view = (host.createView(applicationContext, id, manager.getAppWidgetInfo(id)) as LabHostView).apply { setPadding(0, 0, 0, 0) }
                WidgetSizeMatrix.sizesFor(family).map { case ->
                    val before = view.frames.value
                    view.resizeTo(case, manager, id)
                    val optionsApplied = withTimeoutOrNull(FRAME_TIMEOUT_MS) {
                        while (abs(manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) - case.size.width.value) > 1f) delay(50)
                    } != null
                    if (!optionsApplied) {
                        val options = manager.getAppWidgetOptions(id)
                        Log.w(TAG, "options never matched ${case.label}: min=${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)}x${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)}")
                    }
                    engine.redraw(id)
                    val arrived = withTimeoutOrNull(FRAME_TIMEOUT_MS) { view.frames.first { it > before } } != null
                    for (settle in 0 until if (arrived) MAX_SETTLE_FRAMES else 0) {
                        val seen = view.frames.value
                        if (withTimeoutOrNull(SETTLE_MS) { view.frames.first { it > seen } } == null) break
                    }
                    if (!arrived) CaseResult(style, case, listOf(FitIssue(true, "no frame within ${FRAME_TIMEOUT_MS}ms")), null)
                    else stageAndAudit(style, case, density) { view.also { (it.parent as? FrameLayout)?.removeView(it) } }
                }
            }
        } finally {
            withContext(NonCancellable) {
                ids.forEach(host::deleteAppWidgetId)
                host.stopListening()
                withTimeoutOrNull(CLEANUP_TIMEOUT_MS) {
                    while (repository.snapshot().instances.keys.any { it in ids }) delay(100)
                }
                repository.removeInstances(ids)
                repository.snapshot().trash.filter { it.style.id !in trashBefore }.forEach { repository.deleteForever(it.style.id) }
            }
        }
    }

    private suspend fun stageAndAudit(style: WidgetStyle, case: WidgetSizeCase, density: Float, inflate: (FrameLayout) -> View): CaseResult {
        val width = (case.size.width.value * density).roundToInt()
        val height = (case.size.height.value * density).roundToInt()
        val parent = FrameLayout(this)
        return try {
            parent.addView(inflate(parent))
            val content = window.decorView
            val scale = minOf(1f, content.width / width.toFloat(), content.height / height.toFloat())
            stage.scaleX = scale
            stage.scaleY = scale
            // Sized to the case so a widget wider than the window is scaled down instead of clipped.
            stage.layoutParams = FrameLayout.LayoutParams(width, height)
            stage.addView(parent, FrameLayout.LayoutParams(width, height))
            if (withTimeoutOrNull(FRAME_TIMEOUT_MS) { awaitFrame(parent) } == null) {
                return CaseResult(style, case, listOf(FitIssue(true, "no frame drawn; wake the screen and unlock")), null)
            }
            val issues = WidgetFitAudit.audit(parent, density)
            CaseResult(style, case, issues, capture(parent, scale))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            CaseResult(style, case, listOf(FitIssue(true, "inflate threw ${error::class.simpleName}: ${error.message}")), null)
        } finally {
            stage.removeView(parent)
        }
    }

    private suspend fun awaitFrame(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            suspendCancellableCoroutine { continuation ->
                view.viewTreeObserver.registerFrameCommitCallback { continuation.resume(Unit) }
                view.invalidate()
            }
        } else {
            delay(FALLBACK_FRAME_MS)
        }
    }

    private suspend fun capture(view: View, scale: Float): Bitmap? {
        val origin = IntArray(2).also(view::getLocationInWindow)
        val bounds = Rect(origin[0], origin[1], origin[0] + (view.width * scale).roundToInt(), origin[1] + (view.height * scale).roundToInt())
        if (bounds.isEmpty) return null
        val bitmap = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
        val result = suspendCancellableCoroutine { continuation ->
            PixelCopy.request(window, bounds, bitmap, { continuation.resume(it) }, Handler(Looper.getMainLooper()))
        }
        return bitmap.takeIf { result == PixelCopy.SUCCESS }
    }

    private fun labContext(night: Boolean, fontScale: Float): Context {
        val config = Configuration(resources.configuration).apply {
            this.fontScale = fontScale
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return createConfigurationContext(config)
    }

    private fun logInstalled() {
        val manager = AppWidgetManager.getInstance(this)
        WidgetReceivers.installed(this).forEach { (id, family) ->
            val options = manager.getAppWidgetOptions(id)
            val sizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)?.joinToString { "${it.width.roundToInt()}x${it.height.roundToInt()}" }
            } else null
            Log.i(
                TAG,
                "INSTALLED id=$id $family min=${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)}x${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)} " +
                    "max=${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)}x${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)} sizes=[$sizes]",
            )
        }
    }

    private fun sheet(results: List<CaseResult>, family: WidgetFamily): Bitmap {
        val density = resources.displayMetrics.density
        val scale = SHEET_SCALE
        val sizes = WidgetSizeMatrix.sizesFor(family)
        val styles = results.map { it.style }.distinctBy { it.id }
        val pad = (12 * density * scale).roundToInt()
        val label = (16 * density * scale).roundToInt()
        val cellWidth = (sizes.maxOf { it.size.width.value } * density * scale).roundToInt() + pad * 2
        val cellHeight = (sizes.maxOf { it.size.height.value } * density * scale).roundToInt() + label * 2 + pad * 2
        val sheet = Bitmap.createBitmap(cellWidth * sizes.size, (cellHeight * styles.size).coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(SHEET_BACKGROUND)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = label * 0.8f; typeface = Typeface.DEFAULT_BOLD }
        val failText = Paint(text).apply { color = 0xFFFFB4AB.toInt() }
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        results.forEach { result ->
            val left = sizes.indexOf(result.case) * cellWidth + pad
            val top = styles.indexOfFirst { it.id == result.style.id } * cellHeight + pad
            val failed = result.issues.count { it.failure }
            canvas.drawText("${result.style.displayName()} ${result.case.label}", left.toFloat(), top + label * 0.8f, text)
            if (failed > 0) canvas.drawText("$failed FAIL", left.toFloat(), top + label * 1.8f, failText)
            result.bitmap?.let { bitmap ->
                canvas.save()
                val target = RectF(0f, 0f, result.case.size.width.value * density * scale, result.case.size.height.value * density * scale)
                canvas.translate(left.toFloat(), (top + label * 2).toFloat())
                canvas.drawBitmap(bitmap, null, target, smooth)
                canvas.restore()
            }
        }
        return sheet
    }

    private class CaseResult(val style: WidgetStyle, val case: WidgetSizeCase, val issues: List<FitIssue>, val bitmap: Bitmap?)

    private class LabHost(context: Context) : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView = LabHostView(context)
    }

    private class LabHostView(context: Context) : AppWidgetHostView(context) {
        val frames = MutableStateFlow(0)

        override fun updateAppWidget(remoteViews: RemoteViews?) {
            super.updateAppWidget(remoteViews)
            if (remoteViews != null) frames.value += 1
        }

        fun resizeTo(case: WidgetSizeCase, manager: AppWidgetManager, id: Int) {
            val width = case.size.width.value
            val height = case.size.height.value
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val padding = getDefaultPaddingForWidget(context, appWidgetInfo.provider, null)
                val density = resources.displayMetrics.density
                val padWidth = (padding.left + padding.right) / density
                val padHeight = (padding.top + padding.bottom) / density
                updateAppWidgetSize(Bundle(), listOf(SizeF(width + padWidth, height + padHeight)))
            } else {
                manager.updateAppWidgetOptions(id, Bundle().apply {
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width.roundToInt())
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width.roundToInt())
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height.roundToInt())
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height.roundToInt())
                })
            }
        }
    }

    private companion object {
        const val TAG = "WidgetLab"
        const val HOST_ID = 0x1AB
        const val FRAME_TIMEOUT_MS = 8_000L
        const val CLEANUP_TIMEOUT_MS = 5_000L
        const val FALLBACK_FRAME_MS = 120L
        const val SETTLE_MS = 400L
        const val MAX_SETTLE_FRAMES = 4
        const val SHEET_SCALE = 0.5f
        const val SHEET_BACKGROUND = 0xFF6E6A78.toInt()
        const val MODE_PREVIEW = "preview"
        const val MODE_BOUND = "bound"
        const val EXTRA_MODE = "mode"
        const val EXTRA_FAMILY = "family"
        const val EXTRA_NIGHT = "night"
        const val EXTRA_FONT_SCALE = "fontScale"
        const val EXTRA_WARNINGS = "warnings"
    }
}
