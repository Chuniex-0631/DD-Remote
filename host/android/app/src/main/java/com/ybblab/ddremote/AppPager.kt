// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * App icons in pages that each fill the space, side by side and swiped like a phone's launcher, with dots
 * under them that say how many pages there are and which one shows. A full page and the dots tell at a glance
 * that there is more, where a long list would hide it below the edge.
 */
class AppPager(context: Context) : LinearLayout(context) {
    private val strip = Strip(context)
    private val dots = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
    }
    private var cells: List<View> = emptyList()
    private var columns = 4
    private var page = 0
    private var pages = 1

    init {
        orientation = VERTICAL
        addView(strip, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(dots, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)))
    }

    /** Shows [items], [columnCount] to a row, from the first page. */
    fun setItems(items: List<View>, columnCount: Int) {
        cells = items
        columns = columnCount
        page = 0
        relayout()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h != oldh || w != oldw) post { relayout() }
    }

    private fun relayout() {
        val available = strip.height
        if (available <= 0) return
        val rows = (available / dp(CELL_HEIGHT_DP)).coerceAtLeast(1)
        val perPage = rows * columns
        val chunks = cells.chunked(perPage).ifEmpty { listOf(emptyList()) }
        pages = chunks.size
        page = page.coerceIn(0, pages - 1)
        strip.removeAllViews()
        chunks.forEach { chunk ->
            val grid = GridLayout(context).apply {
                columnCount = columns
                rowCount = rows
                alignmentMode = GridLayout.ALIGN_BOUNDS
            }
            chunk.forEach { cell ->
                (cell.parent as? ViewGroup)?.removeView(cell)
                grid.addView(cell, GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f),
                ).apply { width = 0; height = dp(CELL_HEIGHT_DP) })
            }
            // Empty places keep the last page's icons where the full pages have theirs.
            repeat(perPage - chunk.size) {
                grid.addView(View(context), GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f),
                ).apply { width = 0; height = dp(CELL_HEIGHT_DP) })
            }
            strip.addView(grid, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        strip.place(page.toFloat())
        showDots()
    }

    private fun showDots() {
        dots.removeAllViews()
        dots.visibility = if (pages > 1) View.VISIBLE else View.INVISIBLE
        repeat(pages) { i ->
            val active = i == page
            dots.addView(View(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    setColor(if (active) Color.argb(230, 255, 255, 255) else Color.argb(92, 255, 255, 255))
                }
                layoutParams = LayoutParams(dp(if (active) 16 else 5), dp(5)).apply { marginStart = dp(3); marginEnd = dp(3) }
            })
        }
    }

    private fun settle(target: Int) {
        val to = target.coerceIn(0, pages - 1)
        val from = strip.position
        page = to
        showDots()
        ValueAnimator.ofFloat(from, to.toFloat()).apply {
            duration = 260
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { strip.place(it.animatedValue as Float) }
            start()
        }
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).roundToInt()

    /** The pages side by side; a horizontal drag moves them, and letting go settles on the nearest page. */
    private inner class Strip(context: Context) : FrameLayout(context) {
        var position = 0f
            private set
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startPosition = 0f
        private var dragging = false
        private var velocity: VelocityTracker? = null

        fun place(at: Float) {
            position = at
            for (i in 0 until childCount) getChildAt(i).translationX = (i - at) * width
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            place(position)
        }

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x; downY = event.y; startPosition = position; dragging = false
                    velocity?.recycle(); velocity = VelocityTracker.obtain()
                    velocity?.addMovement(event)
                }
                MotionEvent.ACTION_MOVE -> {
                    velocity?.addMovement(event)
                    val dx = event.x - downX
                    if (pages > 1 && abs(dx) > slop && abs(dx) > abs(event.y - downY)) dragging = true
                }
            }
            return dragging
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            velocity?.addMovement(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (width > 0) place((startPosition - (event.x - downX) / width).coerceIn(-0.25f, pages - 0.75f))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    velocity?.computeCurrentVelocity(1000)
                    val vx = velocity?.xVelocity ?: 0f
                    val target = when {
                        vx < -FLING_DP_S * resources.displayMetrics.density -> startPosition.roundToInt() + 1
                        vx > FLING_DP_S * resources.displayMetrics.density -> startPosition.roundToInt() - 1
                        else -> position.roundToInt()
                    }
                    velocity?.recycle(); velocity = null
                    dragging = false
                    settle(target)
                }
            }
            return true
        }
    }

    private companion object {
        const val CELL_HEIGHT_DP = 96
        const val FLING_DP_S = 400
    }
}
