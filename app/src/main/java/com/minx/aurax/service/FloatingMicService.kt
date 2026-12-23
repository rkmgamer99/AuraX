package com.minx.aurax.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import com.minx.aurax.MainActivity
import kotlin.math.abs

class FloatingMicService : Service() {

    private var windowManager: WindowManager? = null
    private var floatingView: FrameLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val handler = Handler(Looper.getMainLooper())
    private val autoHideRunnable = Runnable { dimAndTuckToEdge() }

    private var screenWidth = 0
    private var bubbleSizePx = 0
    private var isLongPressTriggered = false
    private val longPressRunnable = Runnable {
        isLongPressTriggered = true
        openMainApp()
    }

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        screenWidth = resources.displayMetrics.widthPixels
        bubbleSizePx = dpToPx(56)

        setupFloatingBubble()
        scheduleAutoHide()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFloatingBubble() {
        val container = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(
                    Color.parseColor("#00E5FF"),
                    Color.parseColor("#7C4DFF")
                )
                setStroke(dpToPx(2), Color.parseColor("#E0F7FA"))
            }
            elevation = dpToPx(8).toFloat()
            alpha = 0.95f
        }

        val micIcon = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now)
            setColorFilter(Color.WHITE)
            val padding = dpToPx(14)
            setPadding(padding, padding, padding, padding)
        }

        container.addView(
            micIcon,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            bubbleSizePx,
            bubbleSizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenWidth - bubbleSizePx - dpToPx(8)
            y = resources.displayMetrics.heightPixels / 3
        }

        var initialX = 0
        var initialY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var moved = false

        container.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    handler.removeCallbacks(autoHideRunnable)
                    restoreFullVisibility()

                    initialX = params.x
                    initialY = params.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    moved = false
                    isLongPressTriggered = false

                    handler.postDelayed(longPressRunnable, 650L)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).toInt()
                    val dy = (event.rawY - touchStartY).toInt()

                    if (abs(dx) > dpToPx(6) || abs(dy) > dpToPx(6)) {
                        moved = true
                        handler.removeCallbacks(longPressRunnable)
                    }

                    if (moved) {
                        params.x = initialX + dx
                        params.y = (initialY + dy).coerceIn(
                            dpToPx(24),
                            resources.displayMetrics.heightPixels - bubbleSizePx - dpToPx(48)
                        )
                        updateViewLayoutSafely(view, params)
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    if (!moved && !isLongPressTriggered && event.action == MotionEvent.ACTION_UP) {
                        triggerAuraVoiceListen()
                    }
                    snapToNearestEdge(view, params)
                    scheduleAutoHide()
                    true
                }

                else -> false
            }
        }

        floatingView = container
        layoutParams = params

        try {
            windowManager?.addView(container, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun snapToNearestEdge(view: View, params: WindowManager.LayoutParams) {
        val currentCenter = params.x + (bubbleSizePx / 2)
        val margin = dpToPx(6)
        val targetX = if (currentCenter < screenWidth / 2) {
            margin
        } else {
            screenWidth - bubbleSizePx - margin
        }

        animateX(view, params, params.x, targetX)
    }

    private fun dimAndTuckToEdge() {
        val view = floatingView ?: return
        val params = layoutParams ?: return

        view.animate()
            .alpha(0.38f)
            .scaleX(0.86f)
            .scaleY(0.86f)
            .setDuration(260L)
            .start()

        val isLeft = (params.x + bubbleSizePx / 2) < (screenWidth / 2)
        val tuckedX = if (isLeft) {
            -(bubbleSizePx / 3)
        } else {
            screenWidth - (bubbleSizePx * 2 / 3)
        }
        animateX(view, params, params.x, tuckedX)
    }

    private fun restoreFullVisibility() {
        val view = floatingView ?: return
        view.animate()
            .alpha(0.95f)
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setDuration(150L)
            .start()
    }

    private fun animateX(view: View, params: WindowManager.LayoutParams, startX: Int, endX: Int) {
        ValueAnimator.ofInt(startX, endX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                params.x = animator.animatedValue as Int
                updateViewLayoutSafely(view, params)
            }
            start()
        }
    }

    private fun updateViewLayoutSafely(view: View, params: WindowManager.LayoutParams) {
        try {
            if (view.isAttachedToWindow) {
                windowManager?.updateViewLayout(view, params)
            }
        } catch (_: Exception) {
        }
    }

    private fun scheduleAutoHide() {
        handler.removeCallbacks(autoHideRunnable)
        handler.postDelayed(autoHideRunnable, 4000L)
    }

    private fun triggerAuraVoiceListen() {
        val intent = Intent(this, AuraVoiceService::class.java).apply {
            action = AuraVoiceService.ACTION_TRIGGER_LISTEN
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        floatingView?.let { view ->
            try {
                if (view.isAttachedToWindow) {
                    windowManager?.removeView(view)
                }
            } catch (_: Exception) {
            }
        }
        floatingView = null
        layoutParams = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
