package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight AccessibilityService dedicated to concurrent microphone capture during active
 * in-game VoIP calls (e.g., Honor of Kings team voice chat).
 *
 * Per Android's Sharing Audio Input specification:
 * When an AccessibilityService displays a visible TYPE_ACCESSIBILITY_OVERLAY window on top,
 * Android's AudioPolicyService may permit both the game (MODE_IN_COMMUNICATION / VOICE_COMMUNICATION)
 * and this recorder to receive microphone audio concurrently without muting either app.
 *
 * The overlay uses FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE so all game touches pass straight
 * through with zero interference and zero accessibility window-tree traversal overhead.
 */
class ReplayAccessibilityService : AccessibilityService() {

    private var windowManager: WindowManager? = null
    private var accessibilityOverlayView: View? = null
    private var statusLabel: TextView? = null

    private fun refreshMicLabel() {
        statusLabel?.apply {
            text = if (micSilenced) "麦克风已静音" else "连麦辅助"
            setTextColor(if (micSilenced) Color.rgb(255, 202, 96) else Color.WHITE)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isServiceConnected = true
        _isAccessibilityActive.value = true
        Log.i(tag, "ReplayAccessibilityService connected")

        if (shouldShowOverlay) {
            attachAccessibilityOverlay()
        }
        try {
            onConnectedCallback?.invoke()
        } catch (_: Throwable) {}
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: we never inspect screen content or intercept events during gameplay
    }

    override fun onInterrupt() {
        removeAccessibilityOverlay()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanupServiceState()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanupServiceState()
        super.onDestroy()
    }

    private fun cleanupServiceState() {
        removeAccessibilityOverlay()
        if (instance === this) {
            instance = null
        }
        isServiceConnected = false
        _isAccessibilityActive.value = false
    }

    private fun attachAccessibilityOverlay() {
        mainHandler.post {
            if (accessibilityOverlayView != null || instance !== this || !shouldShowOverlay) return@post
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                windowManager = wm

                val density = resources.displayMetrics.density
                val pillPaddingH = (7 * density).toInt()
                val pillPaddingV = (3 * density).toInt()
                val dotSize = (6 * density).toInt()
                val dotMarginEnd = (5 * density).toInt()

                val container = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(pillPaddingH, pillPaddingV, pillPaddingH, pillPaddingV)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 20 * density
                        setColor(Color.argb(145, 16, 24, 40))
                        setStroke((1 * density).toInt().coerceAtLeast(1), Color.argb(90, 255, 255, 255))
                    }
                    alpha = 0.86f
                    visibility = View.VISIBLE
                }

                val dot = View(this).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.rgb(34, 197, 94))
                    }
                }
                val dotParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                    marginEnd = dotMarginEnd
                }
                container.addView(dot, dotParams)

                val label = TextView(this).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    includeFontPadding = false
                }
                statusLabel = label
                refreshMicLabel()
                container.addView(label)

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = (14 * density).toInt()
                    y = (10 * density).toInt()
                }

                wm.addView(container, params)
                accessibilityOverlayView = container
                isOverlayCurrentlyAttached = true
                Log.i(tag, "TYPE_ACCESSIBILITY_OVERLAY attached for concurrent mic sharing")
            } catch (e: Throwable) {
                Log.w(tag, "Failed to attach TYPE_ACCESSIBILITY_OVERLAY: ${e.message}")
            }
        }
    }

    private fun removeAccessibilityOverlay() {
        mainHandler.post {
            val view = accessibilityOverlayView ?: return@post
            try {
                windowManager?.removeViewImmediate(view)
            } catch (_: Throwable) {
                try {
                    windowManager?.removeView(view)
                } catch (_: Throwable) {}
            }
            accessibilityOverlayView = null
            statusLabel = null
            isOverlayCurrentlyAttached = false
        }
    }

    companion object {
        private const val tag = "ReplayA11yService"
        private val mainHandler = Handler(Looper.getMainLooper())

        @Volatile
        private var instance: ReplayAccessibilityService? = null

        @Volatile
        var isServiceConnected: Boolean = false
            private set

        @Volatile
        var isOverlayCurrentlyAttached: Boolean = false
            private set

        @Volatile
        private var shouldShowOverlay: Boolean = false

        @Volatile
        private var micSilenced = false

        fun setMicSilenced(silenced: Boolean) {
            if (micSilenced == silenced) return
            micSilenced = silenced
            mainHandler.post { instance?.refreshMicLabel() }
        }

        @Volatile
        private var onConnectedCallback: (() -> Unit)? = null

        private val _isAccessibilityActive = MutableStateFlow(false)
        val isAccessibilityActive = _isAccessibilityActive.asStateFlow()

        fun registerOnConnectedCallback(callback: (() -> Unit)?) {
            onConnectedCallback = callback
        }

        fun setOverlayActive(active: Boolean) {
            shouldShowOverlay = active
            if (!active) micSilenced = false
            val service = instance ?: return
            if (active) {
                service.attachAccessibilityOverlay()
            } else {
                service.removeAccessibilityOverlay()
            }
        }

        fun refreshStatus(context: Context): Boolean {
            val enabled = isAccessibilityEnabledInSystem(context)
            if (enabled != _isAccessibilityActive.value) {
                _isAccessibilityActive.value = enabled
            }
            return enabled
        }

        fun isAccessibilityEnabledInSystem(context: Context): Boolean {
            if (isServiceConnected && instance != null) return true
            return try {
                val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                val expectedComponent = ComponentName(context, ReplayAccessibilityService::class.java)
                val enabledList = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                val foundInManager = enabledList?.any { info ->
                    val resolve = info.resolveInfo?.serviceInfo ?: return@any false
                    resolve.packageName == expectedComponent.packageName &&
                        resolve.name == expectedComponent.className
                } == true
                if (foundInManager) return true

                val enabledSetting = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                val flatName = expectedComponent.flattenToString()
                val shortName = expectedComponent.flattenToShortString()
                enabledSetting.split(':').any {
                    it.equals(flatName, ignoreCase = true) || it.equals(shortName, ignoreCase = true)
                }
            } catch (_: Throwable) {
                isServiceConnected
            }
        }

        fun openAccessibilitySettings(context: Context) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
