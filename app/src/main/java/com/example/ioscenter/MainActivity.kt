package com.example.ioscenter

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** شاشة الإعداد: أربع خطوات لمنح الأذونات. */
class MainActivity : Activity() {

    private class Step(val status: TextView, val check: () -> Boolean)

    private val steps = ArrayList<Step>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sv = ScrollView(this)
        sv.setBackgroundColor(Color.rgb(20, 18, 42))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(48), dp(20), dp(30))
        sv.addView(col)
        setContentView(sv)

        text(col, "مركز الإشعارات", 28f, true)
        text(
            col,
            "فعّل الخطوات الأربع بالترتيب. بعد ذلك اسحب من أعلى يسار الشاشة للإشعارات، " +
                "ومن أعلى يمينها لمركز التحكم، فوق أي تطبيق.",
            15f, false
        )

        step(
            col, "١) خدمة إمكانية الوصول (إلزامية)",
            "تكتشف السحب من أعلى الشاشة وتعرض اللوحة فوق التطبيقات.",
            { a11yOn() }, { Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
        )
        step(
            col, "٢) الوصول إلى الإشعارات (إلزامية)",
            "لعرض إشعارات هاتفك الحقيقية وحذفها.",
            { listenerOn() }, { Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
        )
        step(
            col, "٣) تعديل إعدادات النظام (للسطوع وقفل التدوير)",
            "اختياري، لكنه مطلوب لعمل شريط السطوع وقفل التدوير.",
            { Settings.System.canWrite(this) },
            { Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")) }
        )
        step(
            col, "٤) الوصول إلى عدم الإزعاج",
            "اختياري، لتشغيل وضع عدم الإزعاج من اللوحة.",
            { dndOn() }, { Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) }
        )

        text(
            col,
            "ملاحظة: إن كان هاتفك أندرويد 13 أو أحدث وظهر أن الإعداد «مقيّد»، " +
                "افتح معلومات التطبيق ← القائمة ⋮ ← «السماح بالإعدادات المقيّدة» ثم أعد الخطوة.",
            13f, false
        )
    }

    override fun onResume() {
        super.onResume()
        for (s in steps) {
            val ok = s.check()
            s.status.text = if (ok) "✅ مفعّل" else "⬜ غير مفعّل"
            s.status.setTextColor(if (ok) Color.rgb(48, 209, 88) else Color.argb(190, 255, 255, 255))
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun text(parent: LinearLayout, s: String, size: Float, bold: Boolean) {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.setTextColor(Color.WHITE)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        t.setLineSpacing(0f, 1.25f)
        t.setPadding(0, dp(6), 0, dp(10))
        parent.addView(t)
    }

    private fun step(
        parent: LinearLayout,
        title: String,
        desc: String,
        check: () -> Boolean,
        intent: () -> Intent
    ) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(14), dp(16), dp(14))
        val bg = GradientDrawable()
        bg.setColor(Color.argb(40, 255, 255, 255))
        bg.cornerRadius = dp(18).toFloat()
        box.background = bg

        val t = TextView(this)
        t.text = title
        t.textSize = 16f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setTextColor(Color.WHITE)
        box.addView(t)

        val d = TextView(this)
        d.text = desc
        d.textSize = 13f
        d.setTextColor(Color.argb(190, 255, 255, 255))
        d.setPadding(0, dp(4), 0, dp(8))
        box.addView(d)

        val st = TextView(this)
        st.textSize = 14f
        st.gravity = Gravity.START
        box.addView(st)

        val b = Button(this)
        b.text = "فتح الإعداد"
        b.setOnClickListener {
            try {
                startActivity(intent())
            } catch (e: Exception) {
            }
        }
        box.addView(b)

        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(12)
        parent.addView(box, lp)
        steps.add(Step(st, check))
    }

    private fun a11yOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        return s.contains(packageName) && s.contains("CenterService")
    }

    private fun listenerOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return s.contains(packageName)
    }

    private fun dndOn(): Boolean {
        return try {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .isNotificationPolicyAccessGranted
        } catch (e: Exception) {
            false
        }
    }
}
