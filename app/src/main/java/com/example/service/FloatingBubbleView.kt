package com.example.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * Lightweight, 120Hz hardware-accelerated circular viewfinder icon for the floating overlay bubble.
 */
class FloatingBubbleView(context: Context) : View(context) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0F1522")
        style = Paint.Style.FILL
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3338E8FF")
        style = Paint.Style.STROKE
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38E8FF")
        style = Paint.Style.STROKE
    }

    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38E8FF")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val textLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F1F5FB")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val accentDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFB547")
        style = Paint.Style.FILL
    }

    private val arcRect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = minOf(w, h)
        if (minDim <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val radius = minDim * 0.44f

        glowPaint.strokeWidth = minDim * 0.08f
        ringPaint.strokeWidth = minDim * 0.042f
        bracketPaint.strokeWidth = minDim * 0.052f
        textLinePaint.strokeWidth = minDim * 0.046f

        // Base dark obsidian disc
        canvas.drawCircle(cx, cy, radius, bgPaint)
        // Luminous cyan outer aura & precision ring
        canvas.drawCircle(cx, cy, radius * 0.96f, glowPaint)
        canvas.drawCircle(cx, cy, radius * 0.94f, ringPaint)

        // Four corner viewfinder brackets
        val boxHalf = radius * 0.48f
        val leg = boxHalf * 0.52f
        val left = cx - boxHalf
        val top = cy - boxHalf
        val right = cx + boxHalf
        val bottom = cy + boxHalf

        // Top-left
        canvas.drawLine(left, top + leg, left, top, bracketPaint)
        canvas.drawLine(left, top, left + leg, top, bracketPaint)
        // Top-right
        canvas.drawLine(right - leg, top, right, top, bracketPaint)
        canvas.drawLine(right, top, right, top + leg, bracketPaint)
        // Bottom-left
        canvas.drawLine(left, bottom - leg, left, bottom, bracketPaint)
        canvas.drawLine(left, bottom, left + leg, bottom, bracketPaint)
        // Bottom-right
        canvas.drawLine(right - leg, bottom, right, bottom, bracketPaint)
        canvas.drawLine(right, bottom - leg, right, bottom, bracketPaint)

        // Stylized extracted text bars inside viewfinder
        val barLeft = cx - boxHalf * 0.55f
        val barRight = cx + boxHalf * 0.55f
        canvas.drawLine(barLeft, cy - boxHalf * 0.24f, barRight, cy - boxHalf * 0.24f, textLinePaint)
        canvas.drawLine(barLeft, cy + boxHalf * 0.04f, barRight * 0.94f, cy + boxHalf * 0.04f, textLinePaint)
        canvas.drawLine(barLeft, cy + boxHalf * 0.30f, cx + boxHalf * 0.16f, cy + boxHalf * 0.30f, textLinePaint)

        // Warm amber active indicator dot
        canvas.drawCircle(cx + boxHalf * 0.42f, cy + boxHalf * 0.30f, minDim * 0.032f, accentDotPaint)

        arcRect.set(left, top, right, bottom)
    }
}
