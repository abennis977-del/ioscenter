package com.example.ioscenter

import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/** اللوحة الزجاجية: تبويب للإشعارات وتبويب لمركز التحكم. */
class Panel(private val svc: CenterService) : FrameLayout(svc) {

    companion object {
        const val MODE_NOTIF = 0
        const val MODE_CONTROL = 1
        private const val MP = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WC = ViewGroup.LayoutParams.WRAP_CONTENT
    }

    private val handler = Handler(Looper.getMainLooper())
    private val sheet = LinearLayout(svc)
    private val body = FrameLayout(svc)
    private val tabN = TextView(svc)
    private val tabC = TextView(svc)
    private var mode = MODE_NOTIF

    private val tiles = HashMap<String, Tile>()
    private var sliderB: IosSlider? = null
    private var sliderV: IosSlider? = null
    private var notifList: LinearLayout? = null
    private var notifCount: TextView? = null
    private var askedWrite = false

    var torchOn = false
    private var camId: String? = null
    private val cam = svc.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private val sheetH: Int
    private val statusH: Int

    init {
        val dm = resources.displayMetrics
        sheetH = (dm.heightPixels * 0.84f).toInt()
        val sid = resources.getIdentifier("status_bar_height", "dimen", "android")
        statusH = if (sid > 0) resources.getDimensionPixelSize(sid) else svc.dp(24)

        setBackgroundColor(Color.argb(110, 10, 8, 25))
        isClickable = true
        setOnClickListener { svc.closePanel() }

        // خلفية اللوحة
        val bg = GradientDrawable()
        bg.setColor(Color.argb(150, 28, 26, 58))
        val r = svc.dpf(36f)
        bg.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
        sheet.background = bg
        sheet.orientation = LinearLayout.VERTICAL
        sheet.isClickable = true
        sheet.setPadding(svc.dp(14), statusH + svc.dp(4), svc.dp(14), svc.dp(14))
        addView(sheet, FrameLayout.LayoutParams(MP, sheetH))

        // مقبض السحب للإغلاق
        val handleArea = FrameLayout(svc)
        val bar = View(svc)
        val barBg = GradientDrawable()
        barBg.setColor(Color.argb(130, 255, 255, 255))
        barBg.cornerRadius = svc.dpf(3f)
        bar.background = barBg
        handleArea.addView(bar, FrameLayout.LayoutParams(svc.dp(44), svc.dp(5), Gravity.CENTER))
        sheet.addView(handleArea, LinearLayout.LayoutParams(MP, svc.dp(28)))
        var hy = 0f
        handleArea.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> hy = e.rawY
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP ->
                    if (e.rawY - hy < -svc.dp(40)) svc.closePanel()
            }
            true
        }

        // التبويبات
        val tabs = LinearLayout(svc)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.gravity = Gravity.CENTER
        styleTab(tabN, "الإشعارات")
        styleTab(tabC, "مركز التحكم")
        tabN.setOnClickListener { setMode(MODE_NOTIF) }
        tabC.setOnClickListener { setMode(MODE_CONTROL) }
        val tlp = LinearLayout.LayoutParams(WC, WC)
        tlp.setMargins(svc.dp(5), 0, svc.dp(5), 0)
        tabs.addView(tabN, tlp)
        tabs.addView(tabC, tlp)
        sheet.addView(tabs, LinearLayout.LayoutParams(MP, WC))
        sheet.addView(body, LinearLayout.LayoutParams(MP, 0, 1f))

        // الكشاف: مراقبة حالته
        camId = try {
            cam.cameraIdList.firstOrNull { id ->
                val c = cam.getCameraCharacteristics(id)
                c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        } catch (e: Exception) {
            null
        }
        try {
            cam.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == camId) {
                        torchOn = enabled
                        tiles["torch"]?.setOn(enabled)
                    }
                }
            }, handler)
        } catch (e: Exception) {
        }
    }

    // ───────────── الإظهار والإخفاء ─────────────

    fun show(m: Int) {
        setMode(m)
        NotifListener.onChange = {
            if (mode == MODE_NOTIF) refreshNotifs()
        }
        alpha = 0f
        sheet.translationY = -sheetH.toFloat()
        animate().alpha(1f).setDuration(220).start()
        sheet.animate().translationY(0f).setDuration(340)
            .setInterpolator(DecelerateInterpolator(1.6f)).start()
    }

    fun hide(done: () -> Unit) {
        NotifListener.onChange = null
        animate().alpha(0f).setDuration(220).start()
        sheet.animate().translationY(-sheetH.toFloat()).setDuration(240)
            .withEndAction { done() }.start()
    }

    private fun setMode(m: Int) {
        mode = m
        paintTab(tabN, m == MODE_NOTIF)
        paintTab(tabC, m == MODE_CONTROL)
        body.removeAllViews()
        tiles.clear()
        if (m == MODE_NOTIF) {
            body.addView(buildNotifs(), FrameLayout.LayoutParams(MP, MP))
        } else {
            body.addView(buildControl(), FrameLayout.LayoutParams(MP, MP))
            refreshStates()
        }
    }

    private fun styleTab(t: TextView, label: String) {
        t.text = label
        t.textSize = 14f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setPadding(svc.dp(16), svc.dp(8), svc.dp(16), svc.dp(8))
        paintTab(t, false)
    }

    private fun paintTab(t: TextView, selected: Boolean) {
        val d = GradientDrawable()
        d.cornerRadius = svc.dpf(20f)
        d.setColor(if (selected) Color.WHITE else Color.argb(60, 255, 255, 255))
        t.background = d
        t.setTextColor(if (selected) Color.rgb(20, 18, 40) else Color.WHITE)
    }

    // ───────────── الإشعارات ─────────────

    private fun buildNotifs(): View {
        val col = LinearLayout(svc)
        col.orientation = LinearLayout.VERTICAL

        val head = LinearLayout(svc)
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(svc.dp(4), svc.dp(12), svc.dp(4), svc.dp(10))
        val count = TextView(svc)
        count.setTextColor(Color.WHITE)
        count.textSize = 22f
        count.typeface = Typeface.DEFAULT_BOLD
        head.addView(count, LinearLayout.LayoutParams(0, WC, 1f))
        head.addView(pill("مسح الكل") {
            NotifListener.cancelAll()
            NotifListener.items = NotifListener.items.filter { !it.clearable }
            refreshNotifs()
        })
        col.addView(head, LinearLayout.LayoutParams(MP, WC))

        val sv = ScrollView(svc)
        sv.isVerticalScrollBarEnabled = false
        val list = LinearLayout(svc)
        list.orientation = LinearLayout.VERTICAL
        sv.addView(list, FrameLayout.LayoutParams(MP, WC))
        col.addView(sv, LinearLayout.LayoutParams(MP, 0, 1f))

        notifCount = count
        notifList = list
        refreshNotifs()
        return col
    }

    fun refreshNotifs() {
        val list = notifList ?: return
        list.removeAllViews()
        val items = NotifListener.items
        notifCount?.text = if (items.isEmpty()) "الإشعارات" else "الإشعارات (${items.size})"
        if (NotifListener.instance == null) {
            list.addView(message("لم يُفعَّل إذن قراءة الإشعارات بعد.\nافتح التطبيق وفعّله من الخطوة الثانية."))
            return
        }
        if (items.isEmpty()) {
            list.addView(message("🌙\nلا توجد إشعارات"))
            return
        }
        for (item in items) list.addView(card(item))
    }

    private fun message(t: String): View {
        val tv = TextView(svc)
        tv.text = t
        tv.textSize = 16f
        tv.gravity = Gravity.CENTER
        tv.setTextColor(Color.argb(190, 255, 255, 255))
        tv.setPadding(0, svc.dp(70), 0, 0)
        tv.setLineSpacing(0f, 1.3f)
        return tv
    }

    private fun pill(label: String, onClick: () -> Unit): TextView {
        val t = TextView(svc)
        t.text = label
        t.textSize = 13f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setTextColor(Color.WHITE)
        t.setPadding(svc.dp(14), svc.dp(7), svc.dp(14), svc.dp(7))
        val d = GradientDrawable()
        d.cornerRadius = svc.dpf(20f)
        d.setColor(Color.argb(70, 255, 255, 255))
        t.background = d
        t.setOnClickListener { onClick() }
        return t
    }

    private fun ago(ts: Long): String {
        val m = ((System.currentTimeMillis() - ts) / 60000).toInt()
        return when {
            m < 1 -> "الآن"
            m < 60 -> "منذ $m د"
            else -> "منذ ${m / 60} س"
        }
    }

    private fun card(n: NotifItem): View {
        val row = LinearLayout(svc)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.TOP
        row.setPadding(svc.dp(14), svc.dp(12), svc.dp(14), svc.dp(12))
        val bg = GradientDrawable()
        bg.setColor(Color.argb(60, 255, 255, 255))
        bg.cornerRadius = svc.dpf(22f)
        row.background = bg

        val icon = ImageView(svc)
        icon.setImageDrawable(n.icon)
        icon.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(0, 0, v.width, v.height, v.width * 0.24f)
            }
        }
        icon.clipToOutline = true
        row.addView(icon, LinearLayout.LayoutParams(svc.dp(38), svc.dp(38)))

        val col = LinearLayout(svc)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(svc.dp(11), 0, svc.dp(11), 0)

        val top = LinearLayout(svc)
        top.orientation = LinearLayout.HORIZONTAL
        val app = TextView(svc)
        app.text = n.app
        app.textSize = 12f
        app.setTextColor(Color.argb(180, 255, 255, 255))
        app.maxLines = 1
        top.addView(app, LinearLayout.LayoutParams(0, WC, 1f))
        val tm = TextView(svc)
        tm.text = ago(n.time)
        tm.textSize = 12f
        tm.setTextColor(Color.argb(180, 255, 255, 255))
        top.addView(tm, LinearLayout.LayoutParams(WC, WC))
        col.addView(top, LinearLayout.LayoutParams(MP, WC))

        if (n.title.isNotEmpty()) {
            val t = TextView(svc)
            t.text = n.title
            t.textSize = 15f
            t.typeface = Typeface.DEFAULT_BOLD
            t.setTextColor(Color.WHITE)
            t.maxLines = 1
            t.ellipsize = TextUtils.TruncateAt.END
            col.addView(t, LinearLayout.LayoutParams(MP, WC))
        }
        if (n.text.isNotEmpty()) {
            val m = TextView(svc)
            m.text = n.text
            m.textSize = 14f
            m.setTextColor(Color.argb(235, 255, 255, 255))
            m.maxLines = 3
            m.ellipsize = TextUtils.TruncateAt.END
            col.addView(m, LinearLayout.LayoutParams(MP, WC))
        }
        row.addView(col, LinearLayout.LayoutParams(0, WC, 1f))

        val lp = LinearLayout.LayoutParams(MP, WC)
        lp.bottomMargin = svc.dp(8)
        row.layoutParams = lp

        attachSwipe(row, {
            NotifListener.cancel(n.key)
            NotifListener.items = NotifListener.items.filter { it.key != n.key }
            (row.parent as? ViewGroup)?.removeView(row)
            notifCount?.text = if (NotifListener.items.isEmpty()) "الإشعارات"
            else "الإشعارات (${NotifListener.items.size})"
        }, {
            try {
                n.intent?.send()
            } catch (e: Exception) {
            }
            if (n.autoCancel) NotifListener.cancel(n.key)
            svc.closePanel()
        })
        return row
    }

    private fun attachSwipe(v: View, onDismiss: () -> Unit, onTap: () -> Unit) {
        var sx = 0f
        var sy = 0f
        var dx = 0f
        var dragging = false
        val slop = ViewConfiguration.get(svc).scaledTouchSlop
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX
                    sy = e.rawY
                    dx = 0f
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - sx
                    val my = e.rawY - sy
                    if (!dragging && abs(mx) > slop && abs(mx) > abs(my)) {
                        dragging = true
                        view.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    if (dragging) {
                        dx = mx
                        view.translationX = dx
                        view.alpha = 1f - min(abs(dx) / view.width, 0.85f)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging && abs(dx) > view.width * 0.35f) {
                        view.animate().translationX(sign(dx) * view.width).alpha(0f)
                            .setDuration(180).withEndAction { onDismiss() }.start()
                    } else if (dragging) {
                        view.animate().translationX(0f).alpha(1f).setDuration(150).start()
                    } else {
                        onTap()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.animate().translationX(0f).alpha(1f).setDuration(150).start()
                    true
                }
                else -> false
            }
        }
    }

    // ───────────── مركز التحكم ─────────────

    private fun buildControl(): View {
        val sv = ScrollView(svc)
        sv.isVerticalScrollBarEnabled = false
        val col = LinearLayout(svc)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(0, svc.dp(12), 0, svc.dp(12))
        sv.addView(col, FrameLayout.LayoutParams(MP, WC))

        val blue = Color.rgb(10, 132, 255)
        val green = Color.rgb(48, 209, 88)
        val orange = Color.rgb(255, 159, 10)
        val yellow = Color.rgb(255, 214, 10)
        val purple = Color.rgb(94, 92, 230)
        val white = Color.rgb(235, 235, 245)

        col.addView(group(listOf(
            cell("wifi", "📶", "واي فاي", blue) { toggleWifi() },
            cell("bt", "🔷", "بلوتوث", blue) { toggleBluetooth() },
            cell("data", "📡", "بيانات", green) { openDataPanel() },
            cell("air", "✈️", "الطيران", orange) { launch(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }
        )))
        col.addView(group(listOf(
            cell("torch", "🔦", "الكشاف", yellow) { toggleTorch() },
            cell("dnd", "🌙", "عدم الإزعاج", purple) { toggleDnd() },
            cell("rot", "🔒", "قفل التدوير", white) { toggleRotation() },
            cell("saver", "🔋", "توفير الطاقة", green) { launch(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
        )))

        val row = LinearLayout(svc)
        row.orientation = LinearLayout.HORIZONTAL
        val sb = IosSlider(svc, "☀️") { setBrightness(it) }
        val sv2 = IosSlider(svc, "🔊") { setVolume(it) }
        sliderB = sb
        sliderV = sv2
        val l1 = LinearLayout.LayoutParams(0, svc.dp(170), 1f)
        l1.rightMargin = svc.dp(6)
        val l2 = LinearLayout.LayoutParams(0, svc.dp(170), 1f)
        l2.leftMargin = svc.dp(6)
        row.addView(sb, l1)
        row.addView(sv2, l2)
        col.addView(row, LinearLayout.LayoutParams(MP, WC))
        return sv
    }

    private fun group(cells: List<View>): View {
        val g = LinearLayout(svc)
        g.orientation = LinearLayout.HORIZONTAL
        g.setPadding(svc.dp(8), svc.dp(14), svc.dp(8), svc.dp(10))
        val bg = GradientDrawable()
        bg.setColor(Color.argb(55, 255, 255, 255))
        bg.cornerRadius = svc.dpf(30f)
        g.background = bg
        for (c in cells) g.addView(c, LinearLayout.LayoutParams(0, WC, 1f))
        val lp = LinearLayout.LayoutParams(MP, WC)
        lp.bottomMargin = svc.dp(12)
        g.layoutParams = lp
        return g
    }

    private fun cell(key: String, icon: String, label: String, color: Int, action: () -> Unit): View {
        val c = LinearLayout(svc)
        c.orientation = LinearLayout.VERTICAL
        c.gravity = Gravity.CENTER_HORIZONTAL
        val t = Tile(svc, icon, color) {
            action()
            handler.postDelayed({ refreshStates() }, 700)
        }
        tiles[key] = t
        c.addView(t, LinearLayout.LayoutParams(svc.dp(60), svc.dp(60)))
        val l = TextView(svc)
        l.text = label
        l.textSize = 11f
        l.gravity = Gravity.CENTER
        l.maxLines = 1
        l.setTextColor(Color.argb(200, 255, 255, 255))
        l.setPadding(0, svc.dp(5), 0, 0)
        c.addView(l, LinearLayout.LayoutParams(WC, WC))
        return c
    }

    // ───────────── قراءة الحالة ─────────────

    private val appCtx: Context get() = svc.applicationContext

    private fun refreshStates() {
        val cr = svc.contentResolver
        try {
            val wm = appCtx.getSystemService(Context.WIFI_SERVICE) as WifiManager
            tiles["wifi"]?.setOn(wm.isWifiEnabled)
        } catch (e: Exception) {
        }
        try {
            tiles["bt"]?.setOn(BluetoothAdapter.getDefaultAdapter()?.isEnabled == true)
        } catch (e: Exception) {
        }
        try {
            tiles["data"]?.setOn(Settings.Global.getInt(cr, "mobile_data", 1) == 1)
        } catch (e: Exception) {
        }
        try {
            tiles["air"]?.setOn(Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0) == 1)
        } catch (e: Exception) {
        }
        tiles["torch"]?.setOn(torchOn)
        try {
            val nm = svc.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            tiles["dnd"]?.setOn(nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL)
        } catch (e: Exception) {
        }
        try {
            tiles["rot"]?.setOn(Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 1) == 0)
        } catch (e: Exception) {
        }
        try {
            val pm = svc.getSystemService(Context.POWER_SERVICE) as PowerManager
            tiles["saver"]?.setOn(pm.isPowerSaveMode)
        } catch (e: Exception) {
        }
        try {
            val b = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
            sliderB?.value = b * 100 / 255
        } catch (e: Exception) {
        }
        try {
            val am = svc.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (max > 0) sliderV?.value = am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
        } catch (e: Exception) {
        }
    }

    // ───────────── الأفعال ─────────────

    private fun launch(i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            svc.startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(svc, "تعذّر فتح الإعدادات", Toast.LENGTH_SHORT).show()
        }
        handler.postDelayed({ svc.closePanel() }, 150)
    }

    private fun toggleWifi() {
        var ok = false
        try {
            val wm = appCtx.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            ok = wm.setWifiEnabled(!wm.isWifiEnabled)
        } catch (e: Exception) {
        }
        if (!ok) {
            if (Build.VERSION.SDK_INT >= 29) launch(Intent(Settings.Panel.ACTION_WIFI))
            else launch(Intent(Settings.ACTION_WIFI_SETTINGS))
        }
    }

    private fun toggleBluetooth() {
        try {
            val ad = BluetoothAdapter.getDefaultAdapter()
            if (ad == null) {
                Toast.makeText(svc, "لا يوجد بلوتوث", Toast.LENGTH_SHORT).show()
                return
            }
            @Suppress("DEPRECATION")
            val ok = if (ad.isEnabled) ad.disable() else ad.enable()
            if (!ok) launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        } catch (e: Exception) {
            launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
    }

    private fun openDataPanel() {
        if (Build.VERSION.SDK_INT >= 29) launch(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
        else launch(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))
    }

    private fun toggleTorch() {
        try {
            camId?.let { cam.setTorchMode(it, !torchOn) }
        } catch (e: Exception) {
            Toast.makeText(svc, "تعذّر تشغيل الكشاف", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleDnd() {
        try {
            val nm = svc.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.isNotificationPolicyAccessGranted) {
                val on = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                nm.setInterruptionFilter(
                    if (on) NotificationManager.INTERRUPTION_FILTER_ALL
                    else NotificationManager.INTERRUPTION_FILTER_PRIORITY
                )
            } else {
                launch(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
        } catch (e: Exception) {
        }
    }

    private fun needWrite(): Boolean {
        if (Settings.System.canWrite(svc)) return false
        if (!askedWrite) {
            askedWrite = true
            launch(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + svc.packageName)))
        }
        return true
    }

    private fun toggleRotation() {
        if (needWrite()) return
        try {
            val cr = svc.contentResolver
            val locked = Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 1) == 0
            Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, if (locked) 1 else 0)
        } catch (e: Exception) {
        }
    }

    private fun setBrightness(pct: Int) {
        if (needWrite()) return
        try {
            val cr = svc.contentResolver
            Settings.System.putInt(
                cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (pct * 255 / 100).coerceIn(1, 255))
        } catch (e: Exception) {
        }
    }

    private fun setVolume(pct: Int) {
        try {
            val am = svc.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, pct * max / 100, 0)
        } catch (e: Exception) {
        }
    }
}
