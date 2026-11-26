package hu.ha8mz.usbspectrometer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.pow

class SpectrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 255, 255, 255)
        strokeWidth = 2f
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 255, 255, 255)
        textSize = 28f
    }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var values: FloatArray = floatArrayOf()
    private var minNm = 250f
    private var maxNm = 1000f

    fun updateSpectrum(newValues: FloatArray, minNm: Float = 250f, maxNm: Float = 1000f) {
        this.values = newValues
        this.minNm = minNm
        this.maxNm = maxNm
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (values.isEmpty()) {
            return
        }

        val contentLeft = 50f
        val contentTop = 16f
        val contentRight = width - 16f
        val contentBottom = height - 42f
        val contentWidth = max(1f, contentRight - contentLeft)
        val contentHeight = max(1f, contentBottom - contentTop)

        canvas.drawLine(contentLeft, contentBottom, contentRight, contentBottom, axisPaint)

        drawAxisTicks(canvas, contentLeft, contentBottom, contentWidth)

        val maxValue = values.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        val barWidth = contentWidth / values.size

        values.forEachIndexed { i, value ->
            val ratio = (value / maxValue).coerceIn(0f, 1f)
            val nm = minNm + (maxNm - minNm) * (i.toFloat() / (values.size - 1).coerceAtLeast(1))
            barPaint.color = wavelengthToColor(nm)

            val left = contentLeft + i * barWidth
            val right = left + barWidth + 1f
            val top = contentBottom - ratio * contentHeight
            canvas.drawRect(left, top, right, contentBottom, barPaint)
        }
    }

    private fun drawAxisTicks(canvas: Canvas, left: Float, bottom: Float, widthPx: Float) {
        val ticks = intArrayOf(250, 400, 550, 700, 850, 1000)
        ticks.forEach { nm ->
            val ratio = (nm - minNm) / (maxNm - minNm)
            if (ratio in 0f..1f) {
                val x = left + ratio * widthPx
                canvas.drawLine(x, bottom, x, bottom + 10f, axisPaint)
                canvas.drawText("${nm}nm", x - 28f, bottom + 32f, labelPaint)
            }
        }
    }

    private fun wavelengthToColor(nm: Float): Int {
        if (nm < 380f || nm > 780f) {
            return Color.BLACK
        }

        val r: Float
        val g: Float
        val b: Float
        when {
            nm < 440f -> {
                r = -(nm - 440f) / (440f - 380f)
                g = 0f
                b = 1f
            }
            nm < 490f -> {
                r = 0f
                g = (nm - 440f) / (490f - 440f)
                b = 1f
            }
            nm < 510f -> {
                r = 0f
                g = 1f
                b = -(nm - 510f) / (510f - 490f)
            }
            nm < 580f -> {
                r = (nm - 510f) / (580f - 510f)
                g = 1f
                b = 0f
            }
            nm < 645f -> {
                r = 1f
                g = -(nm - 645f) / (645f - 580f)
                b = 0f
            }
            else -> {
                r = 1f
                g = 0f
                b = 0f
            }
        }

        val attenuation = when {
            nm < 420f -> 0.35f + 0.65f * (nm - 380f) / (420f - 380f)
            nm > 700f -> 0.35f + 0.65f * (780f - nm) / (780f - 700f)
            else -> 1f
        }

        val gamma = 0.8
        val red = (255f * ((r * attenuation).toDouble().pow(gamma))).toInt().coerceIn(0, 255)
        val green = (255f * ((g * attenuation).toDouble().pow(gamma))).toInt().coerceIn(0, 255)
        val blue = (255f * ((b * attenuation).toDouble().pow(gamma))).toInt().coerceIn(0, 255)

        return Color.rgb(red, green, blue)
    }
}
