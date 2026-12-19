package com.example.ioscenter

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout

/**
 * خدمة إمكانية الوصول: تضع شريطاً شفافاً رفيعاً أعلى الشاشة،
 * فإذا سحبت منه للأسفل تظهر اللوحة فوق أي تطبيق.
 *  - النصف الأيسر  → الإشعارات
 *  - النصف الأيمن  → مركز التحكم
 */
class CenterService : AccessibilityService() {

    private lateinit var wm: WindowManager
    private var strip: LinearLayout? = null
    private var panel: Panel? = null
    private var panelShown = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        panel = Panel(this)
        addStrip()
    }

    private fun addStrip() {
        val s = LinearLayout(this)
        s.orientation = LinearLayout.HORIZONTAL
        val left = View(this)
        val right = View(this)
        left.setOnTouchListener(swipeDown(Panel.MODE_NOTIF))
        right.setOnTouchListener(swipeDown(Panel.MODE_CONTROL))
        s.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        s.addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))

        val lp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(22),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP
        try {
            wm.addView(s, lp)
            strip = s
        } catch (e: Exception) {
        }
    }

    private fun swipeDown(mode: Int): View.OnTouchListener {
        var startY = 0f
        var fired = false
        return View.OnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = e.rawY
                    fired = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!fired && e.rawY - startY > dp(36)) {
                        fired = true
                        openPanel(mode)
                    }
                }
            }
            true
        }
    }

    fun openPanel(mode: Int) {
        if (panelShown) return
        val p = panel ?: return
        panelShown = true
        // إن كانت اللوحة ما تزال عالقة من إغلاق سابق، أزلها أولاً
        try {
            wm.removeView(p)
        } catch (e: Exception) {
        }

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val lp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= 31) {
            // تمويه الخلفية (يعمل إن دعمه النظام/الجهاز، وإلا تبقى شفافية فقط)
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            lp.blurBehindRadius = 60
        }
        try {
            wm.addView(p, lp)
            p.show(mode)
        } catch (e: Exception) {
            panelShown = false
        }
    }

    fun closePanel() {
        if (!panelShown) return
        panelShown = false
        val p = panel ?: return
        p.hide {
            if (!panelShown) {
                try {
                    wm.removeView(p)
                } catch (e: Exception) {
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!panelShown || event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.packageName?.toString() != packageName
        ) {
            closePanel()
        }
    }

    override fun onInterrupt() {}

    private fun cleanup() {
        panelShown = false
        try {
            panel?.let { wm.removeView(it) }
        } catch (e: Exception) {
        }
        try {
            strip?.let { wm.removeView(it) }
        } catch (e: Exception) {
        }
        strip = null
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }
}
