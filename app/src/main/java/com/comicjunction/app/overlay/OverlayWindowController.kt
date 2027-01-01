package com.comicjunction.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

internal class OverlayWindowController(
    private val context: Context,
    private val windowManager: WindowManager
) {
    fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachWindowDrag(
        handle: View,
        onlyWhenCollapsed: Boolean,
        isCollapsed: () -> Boolean,
        layoutParams: () -> WindowManager.LayoutParams?,
        rootView: () -> View?,
        onExpandedMoved: (x: Int, y: Int) -> Unit,
        onTap: (() -> Unit)? = null
    ) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        handle.setOnTouchListener { _, event ->
            val params = layoutParams() ?: return@setOnTouchListener false
            val root = rootView() ?: return@setOnTouchListener false
            if (onlyWhenCollapsed && !isCollapsed()) return@setOnTouchListener false

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (abs(dx) > dp(4) || abs(dy) > dp(4)) moved = true
                    if (moved) {
                        val dm = context.resources.displayMetrics
                        params.x = (startX + dx.toInt()).coerceIn(0, (dm.widthPixels - dp(48)).coerceAtLeast(0))
                        params.y = (startY + dy.toInt()).coerceIn(0, (dm.heightPixels - dp(48)).coerceAtLeast(0))
                        if (!isCollapsed()) {
                            onExpandedMoved(params.x, params.y)
                        }
                        runCatching { windowManager.updateViewLayout(root, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) onTap?.invoke()
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachResizeDrag(
        handle: View,
        layoutParams: () -> WindowManager.LayoutParams?,
        rootView: () -> View?,
        onResized: (widthPx: Int, heightPx: Int) -> Unit
    ) {
        var downRawX = 0f
        var downRawY = 0f
        var startW = 0
        var startH = 0

        handle.setOnTouchListener { _, event ->
            val params = layoutParams() ?: return@setOnTouchListener false
            val root = rootView() ?: return@setOnTouchListener false
            val dm = context.resources.displayMetrics

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startW = params.width
                    startH = params.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    val maxW = dm.widthPixels - dp(8)
                    val maxH = (dm.heightPixels * 0.86f).toInt()
                    val nextW = (startW + dx).coerceIn(dp(190), maxW)
                    val nextH = (startH + dy).coerceIn(dp(200), maxH)
                    params.width = nextW
                    params.height = nextH
                    onResized(nextW, nextH)
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                else -> false
            }
        }
    }

    fun makeHeaderChip(text: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            this.text = text
            setTextColor(Color.parseColor("#A0A3BD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            gravity = Gravity.CENTER
            setPadding(dp(7), dp(3), dp(7), dp(3))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#252538"))
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(4) }
            setOnClickListener { onClick() }
        }
    }

    fun makeHeaderIcon(symbol: String, tint: Int = Color.parseColor("#F3F4FA"), onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = symbol
            setTextColor(tint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            setOnClickListener { onClick() }
        }
    }

    fun makeFooterButton(label: String, primary: Boolean = false, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(if (primary) Color.WHITE else Color.parseColor("#F3F4FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = if (primary) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (primary) "#FF8B7CFF" else "#FF252538"))
                cornerRadius = dp(9).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { onClick() }
        }
    }
}
