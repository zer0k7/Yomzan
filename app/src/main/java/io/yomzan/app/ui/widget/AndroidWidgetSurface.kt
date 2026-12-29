package io.yomzan.app.ui.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import io.yomzan.app.R
import io.yomzan.app.domain.model.ThemeMode
import io.yomzan.app.domain.model.UserSettings
import kotlin.math.roundToInt

internal class AndroidWidgetSurface(
    private val context: Context, settings: UserSettings, face: Face, widthDp: Int, heightDp: Int
) : WidgetSurface {
    private companion object {
        const val MAX_BITMAP_SIDE = 840
        const val MIN_TEXT_SCALE = 0.78f
    }

    private val config = context.resources.configuration
    private val light = settings.themeMode == ThemeMode.LIGHT ||
        (settings.themeMode == ThemeMode.DYNAMIC && config.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES)
    private val accent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && settings.themeMode == ThemeMode.DYNAMIC) {
        context.getColor(if (light) android.R.color.system_accent1_700 else android.R.color.system_accent1_200)
    } else (if (light) settings.accentColor.secondaryColorLong else settings.accentColor.primaryColorLong).toInt()
    val background = when {
        light -> R.drawable.widget_background_light
        settings.themeMode == ThemeMode.AMOLED -> R.drawable.widget_background_black
        else -> R.drawable.bg_widget_card
    }
    val backgroundColor = when {
        light -> R.color.widget_light_card
        settings.themeMode == ThemeMode.AMOLED -> R.color.brand_background_amoled
        else -> R.color.widget_bg
    }
    override val colors = WidgetColors(
        context.getColor(if (light) R.color.widget_light_ink else R.color.widget_on_surface),
        context.getColor(if (light) R.color.widget_light_muted else R.color.widget_on_surface_variant),
        accent, Color.argb(54, Color.red(accent), Color.green(accent), Color.blue(accent))
    )
    private val compact = face == Face.PILL
    private val square = face == Face.GOAL || face == Face.ZEN
    override val width = if (widthDp > 0) widthDp.coerceAtLeast(if (compact || square) 110 else 180).toFloat()
        else if (square) 150f else 300f
    override val height = if (heightDp > 0) heightDp.coerceAtLeast(if (compact) 44 else 90).toFloat()
        else if (compact) 64f else 150f
    private val scale = minOf(context.resources.displayMetrics.density, MAX_BITMAP_SIDE / maxOf(width, height))
    val bitmap = Bitmap.createBitmap((width * scale).roundToInt(), (height * scale).roundToInt(), Bitmap.Config.ARGB_8888)
    val description = StringBuilder()
    private val canvas = Canvas(bitmap).apply { scale(this@AndroidWidgetSurface.scale, this@AndroidWidgetSurface.scale) }
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)

    override fun label(id: Int, vararg args: Any) = context.getString(id, *args)

    override fun text(value: String, x: Float, centerY: Float, span: Float, size: Float, color: Int, bold: Boolean, align: Float) {
        if (description.isNotEmpty()) description.append(", ")
        description.append(value)
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.textSize = size * config.fontScale.coerceIn(0.9f, 1.18f)
        if (paint.measureText(value) > span) {
            paint.textSize = maxOf(size * MIN_TEXT_SCALE, paint.textSize * span / paint.measureText(value))
        }
        val fitted = TextUtils.ellipsize(value, paint, span, TextUtils.TruncateAt.END).toString()
        canvas.drawText(fitted, x + (span - paint.measureText(fitted)) * align, centerY - (paint.ascent() + paint.descent()) / 2, paint)
    }

    override fun bar(x: Float, y: Float, width: Float, height: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        val radius = minOf(width, height) / 2
        canvas.drawRoundRect(x, y, x + width, y + height, radius, radius, paint)
    }

    override fun arc(x: Float, y: Float, radius: Float, sweep: Float, color: Int) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 9f
        if (sweep > 0) canvas.drawArc(x - radius, y - radius, x + radius, y + radius, -90f, sweep, false, paint)
    }
}
