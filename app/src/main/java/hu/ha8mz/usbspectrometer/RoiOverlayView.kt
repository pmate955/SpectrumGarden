package hu.ha8mz.usbspectrometer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

class RoiOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = Color.rgb(0, 255, 160)
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(85, 0, 0, 0)
    }

    private val centerLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.rgb(255, 210, 0)
    }

    private var centerXNorm = 0.5f
    private var centerYNorm = 0.5f
    private var widthNorm = 0.55f
    private val heightNorm = 0.22f

    var onRoiChanged: ((RectF) -> Unit)? = null

    fun moveBy(dxNorm: Float, dyNorm: Float) {
        centerXNorm = clamp(centerXNorm + dxNorm, widthNorm / 2f, 1f - widthNorm / 2f)
        centerYNorm = clamp(centerYNorm + dyNorm, heightNorm / 2f, 1f - heightNorm / 2f)
        invalidate()
        onRoiChanged?.invoke(getRoiNormalized())
    }

    fun adjustWidth(deltaNorm: Float) {
        widthNorm = clamp(widthNorm + deltaNorm, 0.08f, 0.95f)
        centerXNorm = clamp(centerXNorm, widthNorm / 2f, 1f - widthNorm / 2f)
        invalidate()
        onRoiChanged?.invoke(getRoiNormalized())
    }

    fun setRoi(centerX: Float, centerY: Float, width: Float) {
        widthNorm = clamp(width, 0.08f, 0.95f)
        centerXNorm = clamp(centerX, widthNorm / 2f, 1f - widthNorm / 2f)
        centerYNorm = clamp(centerY, heightNorm / 2f, 1f - heightNorm / 2f)
        invalidate()
    }

    fun getRoiNormalized(): RectF {
        val halfWidth = widthNorm / 2f
        val halfHeight = heightNorm / 2f
        return RectF(
            centerXNorm - halfWidth,
            centerYNorm - halfHeight,
            centerXNorm + halfWidth,
            centerYNorm + halfHeight
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val roi = getRoiNormalized()
        val pxRect = RectF(
            roi.left * width,
            roi.top * height,
            roi.right * width,
            roi.bottom * height
        )

        canvas.drawRect(pxRect, fillPaint)
        canvas.drawRect(pxRect, strokePaint)

        // Draw a center line to indicate the extraction axis.
        val centerY = (pxRect.top + pxRect.bottom) * 0.5f
        canvas.drawLine(pxRect.left, centerY, pxRect.right, centerY, centerLinePaint)
    }

    private fun clamp(value: Float, minValue: Float, maxValue: Float): Float {
        if (minValue > maxValue) {
            return max(value, maxValue)
        }
        return value.coerceIn(minValue, maxValue)
    }
}
