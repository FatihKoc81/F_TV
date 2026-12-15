package com.iptvplayer.app

import android.app.Activity
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * İBRAHİM giriş şifresi (sahip 2026-12-15: "televizyona koyacağız, şifreyi girerek uygulamaya girilebilsin, 4 haneli").
 * İlk açılışta 4 haneli şifre iki kez girilerek belirlenir; sonra her açılışta sorulur. Yalnız özeti (SHA-256) saklanır.
 * Şifre unutulursa: Ayarlar > Uygulamalar > İBRAHİM > Verileri temizle.
 */
object AppLock {
    private const val PREFS = "app_lock"
    @Volatile private var unlocked = false

    private fun hash(pin: String) = java.security.MessageDigest.getInstance("SHA-256")
        .digest(("ibrahim-lock:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }

    fun show(activity: Activity, onOk: () -> Unit) {
        // Birim testleri (Robolectric) uygulamanın kendisini açar
        if (unlocked || android.os.Build.FINGERPRINT == "robolectric") { onOk(); return }
        val prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        val saved = prefs.getString("pin", null)
        var first: String? = null
        val d = activity.resources.displayMetrics.density
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(0xFF0B0B10.toInt()); setPadding((32 * d).toInt(), (32 * d).toInt(), (32 * d).toInt(), (32 * d).toInt())
        }
        val title = TextView(activity).apply {
            textSize = 26f; setTextColor(0xFFFFFFFF.toInt()); gravity = Gravity.CENTER
            text = if (saved == null) "${BuildConfig.APP_NAME}: 4 haneli şifre belirleyin" else "${BuildConfig.APP_NAME}: şifreyi girin"
        }
        val note = TextView(activity).apply { textSize = 18f; setTextColor(0xFFFF6B6B.toInt()); gravity = Gravity.CENTER }
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(4)); textSize = 32f; gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFF777777.toInt()); hint = "••••"
            imeOptions = EditorInfo.IME_ACTION_DONE; minEms = 4
        }
        fun submit() {
            val pin = input.text.toString()
            if (pin.length != 4) { note.text = "Şifre 4 haneli olmalı"; return }
            when {
                saved != null -> if (hash(pin) == saved) { unlocked = true; onOk() } else { note.text = "Şifre yanlış"; input.setText("") }
                first == null -> { first = pin; input.setText(""); note.text = ""; title.text = "Aynı şifreyi tekrar girin" }
                first == pin -> { prefs.edit().putString("pin", hash(pin)).commit(); unlocked = true; onOk() }
                else -> { first = null; input.setText(""); note.text = "Şifreler aynı değil, baştan girin"
                    title.text = "${BuildConfig.APP_NAME}: 4 haneli şifre belirleyin" }
            }
        }
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { if (s?.length == 4) input.post { submit() } }
        })
        val ok = Button(activity).apply { text = "Gir"; textSize = 20f; setOnClickListener { submit() } }
        val lp = { LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (16 * d).toInt() } }
        root.addView(title); root.addView(input, lp()); root.addView(ok, lp()); root.addView(note, lp())
        activity.setContentView(root)
        input.requestFocus()
    }
}
