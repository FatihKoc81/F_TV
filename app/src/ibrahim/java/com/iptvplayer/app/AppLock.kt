package com.iptvplayer.app

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * İBRAHİM giriş şifresi (sahip 2026-12-15): 4 haneli, ilk açılışta sahip belirler (iki kez girilir); sonra HER girişte sorulur:
 * uygulama açılınca ve arka plandan (Ana ekran tuşu vb.) geri dönülünce. Yalnız özeti (SHA-256) saklanır.
 * Şifre unutulursa: Ayarlar > Uygulamalar > İBRAHİM > Verileri temizle.
 */
object AppLock {
    const val PREFS = "app_lock"
    @Volatile var unlocked = false
    private var started = 0
    private var installed = false

    fun hash(pin: String) = java.security.MessageDigest.getInstance("SHA-256")
        .digest(("ibrahim-lock:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }

    fun install(app: Application) {
        if (installed) return
        installed = true
        // Birim testleri (Robolectric) uygulamanın kendisini açar
        if (android.os.Build.FINGERPRINT == "robolectric") { unlocked = true; return }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) {
                started++
                if (!unlocked && a !is LockActivity)
                    a.startActivity(Intent(a, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
            }
            override fun onActivityStopped(a: Activity) {
                started--
                // Uygulama tamamen arka plana geçti: bir sonraki girişte şifre yeniden sorulur
                if (started <= 0 && !a.isChangingConfigurations) { started = 0; unlocked = false }
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }
}

/** Şifre ekranı: uygulamanın üstünde açılır; doğru şifreyle kapanır, Geri ile uygulama arka plana gider. */
class LockActivity : Activity() {
    private var first: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(AppLock.PREFS, MODE_PRIVATE)
        val d = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(0xFF0B0B10.toInt()); setPadding((32 * d).toInt(), (32 * d).toInt(), (32 * d).toInt(), (32 * d).toInt())
        }
        fun setupTitle() = if (prefs.getString("pin", null) == null) "${BuildConfig.APP_NAME}: 4 haneli şifre belirleyin" else "${BuildConfig.APP_NAME}: şifreyi girin"
        val title = TextView(this).apply { textSize = 26f; setTextColor(0xFFFFFFFF.toInt()); gravity = Gravity.CENTER; text = setupTitle() }
        val note = TextView(this).apply { textSize = 18f; setTextColor(0xFFFF6B6B.toInt()); gravity = Gravity.CENTER }
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(4)); textSize = 32f; gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFF777777.toInt()); hint = "••••"
            imeOptions = EditorInfo.IME_ACTION_DONE; minEms = 4
        }
        fun done() { AppLock.unlocked = true; finish(); overridePendingTransition(0, 0) }
        fun submit() {
            val pin = input.text.toString()
            if (pin.length != 4) { note.text = "Şifre 4 haneli olmalı"; return }
            val saved = prefs.getString("pin", null)
            when {
                saved != null -> if (AppLock.hash(pin) == saved) done() else { note.text = "Şifre yanlış"; input.setText("") }
                first == null -> { first = pin; input.setText(""); note.text = ""; title.text = "Aynı şifreyi tekrar girin" }
                first == pin -> { prefs.edit().putString("pin", AppLock.hash(pin)).commit(); done() }
                else -> { first = null; input.setText(""); note.text = "Şifreler aynı değil, baştan girin"; title.text = setupTitle() }
            }
        }
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { if (s?.length == 4) input.post { submit() } }
        })
        val ok = Button(this).apply { text = "Gir"; textSize = 20f; setOnClickListener { submit() } }
        val lp = { LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (16 * d).toInt() } }
        root.addView(title); root.addView(input, lp()); root.addView(ok, lp()); root.addView(note, lp())
        setContentView(root)
        input.requestFocus()
    }

    @Deprecated("Geri: şifresiz geçilemez, uygulama arka plana gider")
    override fun onBackPressed() { moveTaskToBack(true) }
}
