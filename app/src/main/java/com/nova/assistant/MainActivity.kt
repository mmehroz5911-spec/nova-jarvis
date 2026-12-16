package com.nova.assistant

import android.Manifest
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sin

data class ThemePalette(val name: String, val bg: Int, val primary: Int, val secondary: Int)

class OrbView(context: Context) : View(context) {
    var color: Int = Color.parseColor("#00F5FF")
        set(value) {
            field = value
            invalidate()
        }
    var busy: Boolean = false
    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!anim.isStarted) anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    private fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val base = minOf(width, height) / 2f
        val speed = if (busy) 2.5f else 1f
        val pulse = 1f + 0.06f * speed * sin(phase * 2f * Math.PI.toFloat())
        paint.shader = RadialGradient(
            cx, cy, base * pulse,
            intArrayOf(withAlpha(color, 230), withAlpha(color, 90), Color.TRANSPARENT),
            floatArrayOf(0.2f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, base * pulse, paint)
        paint.shader = RadialGradient(
            cx - base * 0.1f, cy - base * 0.1f, base * 0.4f,
            intArrayOf(Color.WHITE, color),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, base * 0.38f, paint)
    }
}

class MainActivity : AppCompatActivity() {

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
    }

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private val themes = listOf(
        ThemePalette("Cyber NOVA (Cyan & Pink)", Color.parseColor("#0A0A1A"), Color.parseColor("#00F5FF"), Color.parseColor("#FF2EC4")),
        ThemePalette("Iron JARVIS (Gold & Red)", Color.parseColor("#120905"), Color.parseColor("#FFB300"), Color.parseColor("#FF3D00")),
        ThemePalette("Royal Neon (Purple & Mint)", Color.parseColor("#0E061A"), Color.parseColor("#B967FF"), Color.parseColor("#05FFA1")),
        ThemePalette("Matrix Hacker (Green & Cyan)", Color.parseColor("#041208"), Color.parseColor("#00FF66"), Color.parseColor("#00E5FF")),
        ThemePalette("Pink Glow (Hot Pink & Ice)", Color.parseColor("#1A0714"), Color.parseColor("#FF4DD2"), Color.parseColor("#7DF9FF")),
        ThemePalette("Electric Ice (Blue & Violet)", Color.parseColor("#050E1C"), Color.parseColor("#38BDF8"), Color.parseColor("#A855F7"))
    )

    private val langs = arrayOf("ur-PK", "en-US", "pa-IN", "hi-IN")
    private val langNames = arrayOf("Urdu", "English", "Punjabi", "Hindi")
    private val genderNames = arrayOf("Ladki (Female)", "Ladka (Male)")
    private val relationNames = arrayOf("Qareebi Dost (Best Friend)", "Bhai / Behen", "Dil ke Qareeb (Companion)", "Ustad (Wise Mentor)")
    private val emotionNames = arrayOf("Kam (Seedha)", "Natural Insaan", "Boht Jazbaati & Caring")

    private lateinit var prefs: SharedPreferences
    private lateinit var rootLayout: LinearLayout
    private lateinit var orb: OrbView
    private lateinit var nameView: TextView
    private lateinit var status: TextView
    private lateinit var scroll: ScrollView
    private lateinit var chatBox: LinearLayout
    private lateinit var input: EditText
    private lateinit var sendBtn: TextView

    private val bubbles = mutableListOf<Pair<TextView, Boolean>>()
    private val history = JSONArray()
    private var busy = false
    private var convoMode = false
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val spoken = if (res.resultCode == RESULT_OK) {
            res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        } else null
        if (spoken.isNullOrBlank()) {
            if (convoMode) {
                convoMode = false
                status.text = "baat-cheet mode band"
            }
        } else {
            sendText(spoken)
        }
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val granted = res.values.count { it }
        addBubble("$granted permissions grant ho gayi! Ab aap mobile controls use kar sakte hain.", false)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun currentTheme(): ThemePalette = themes[prefs.getInt("themeIdx", 0).coerceIn(0, themes.lastIndex)]
    private fun assistantName(): String = prefs.getString("name", "NOVA") ?: "NOVA"
    private fun userName(): String = prefs.getString("userName", "Dost") ?: "Dost"
    private fun voiceLang(): String = prefs.getString("voiceLang", "ur-PK") ?: "ur-PK"
    private fun isFemale(): Boolean = prefs.getInt("gender", 0) == 0
    private fun pitch(): Float = prefs.getFloat("pitchVal", if (isFemale()) 1.18f else 0.85f).coerceIn(0.6f, 1.5f)
    private fun speed(): Float = prefs.getFloat("speedVal", 1.0f).coerceIn(0.6f, 1.5f)
    private fun speakOn(): Boolean = prefs.getBoolean("speak", true) || convoMode
    private fun offlineOnly(): Boolean = prefs.getBoolean("offlineOnly", false)
    private fun ctrlOn(key: String): Boolean = prefs.getBoolean(key, true)

    private fun tintAlpha(c: Int, alpha: Int): Int = (c and 0x00FFFFFF) or (alpha shl 24)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("nova", MODE_PRIVATE)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        rootLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(6), dp(8))
        }
        orb = OrbView(this)
        header.addView(orb, LinearLayout.LayoutParams(dp(64), dp(64)))

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        nameView = TextView(this).apply {
            text = assistantName()
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
        }
        status = TextView(this).apply {
            text = if (offlineOnly()) "offline mode ready" else "taiyar hoon"
            textSize = 12f
        }
        titleBox.addView(nameView)
        titleBox.addView(status)
        header.addView(titleBox, LinearLayout.LayoutParams(0, WRAP, 1f))

        header.addView(iconBtn("📱") { showControls() })
        header.addView(iconBtn("🗣") { toggleConvo() })
        header.addView(iconBtn("🧠") { showMemory() })
        header.addView(iconBtn("⚙️") { showSettings() })
        rootLayout.addView(header)

        scroll = ScrollView(this)
        chatBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        scroll.addView(chatBox)
        rootLayout.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(6), dp(10))
        }
        input = EditText(this).apply {
            hint = "${assistantName()} se baat karo..."
            setHintTextColor(Color.parseColor("#88FFFFFF"))
            setTextColor(Color.WHITE)
            maxLines = 4
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        bar.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f))

        val micBtn = TextView(this).apply {
            text = "🎙"
            textSize = 25f
            setPadding(dp(10), dp(6), dp(6), dp(6))
            setOnClickListener {
                tts?.stop()
                startListening()
            }
        }
        bar.addView(micBtn)

        sendBtn = TextView(this).apply {
            text = "➤"
            textSize = 25f
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener { send() }
        }
        bar.addView(sendBtn)
        rootLayout.addView(bar)
        setContentView(rootLayout)
        applyTheme()

        val hasKey = !(prefs.getString("apiKey", "") ?: "").isBlank()
        val greet = if (isFemale()) {
            "Assalam-o-Alaikum ${userName()}! Main ${assistantName()} hoon, tumhari dost. ${if (hasKey) "Bolo ya likho, aaj kya karna hai?" else "Abhi Offline Brain ON hai — mobile commands aur offline baat kar sakte ho, ya ⚙️ mein Gemini API key daal do."}"
        } else {
            "Assalam-o-Alaikum ${userName()}! Main ${assistantName()} hoon, tera dost. ${if (hasKey) "Bol ya likh, aaj kya scene hai?" else "Abhi Offline Brain ON hai — mobile commands aur offline baat chalegi, ya ⚙️ mein Gemini API key daal do."}"
        }
        addBubble(greet, false)

        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onError(utteranceId: String?) {
                        runOnUiThread { orb.busy = false }
                    }
                    override fun onDone(utteranceId: String?) {
                        runOnUiThread {
                            orb.busy = false
                            if (convoMode && !busy) startListening()
                        }
                    }
                })
                applyVoice()
            }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    private fun applyTheme() {
        val t = currentTheme()
        window.statusBarColor = t.bg
        window.navigationBarColor = t.bg
        rootLayout.setBackgroundColor(t.bg)
        orb.color = t.primary
        nameView.text = assistantName()
        nameView.setTextColor(t.primary)
        nameView.setShadowLayer(18f, 0f, 0f, t.primary)
        status.setTextColor(t.secondary)
        input.hint = "${assistantName()} se baat karo..."
        input.background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(tintAlpha(t.primary, 22))
            setStroke(dp(2), t.primary)
        }
        sendBtn.setTextColor(t.secondary)
        for ((tv, mine) in bubbles) {
            styleBubble(tv, mine, t)
        }
    }

    private fun styleBubble(tv: TextView, mine: Boolean, t: ThemePalette) {
        val c = if (mine) t.secondary else t.primary
        tv.background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(tintAlpha(c, 45))
            setStroke(dp(1), c)
        }
    }

    private fun iconBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 21f
        setPadding(dp(6), dp(6), dp(6), dp(6))
        setOnClickListener { onClick() }
    }

    private fun addBubble(msg: String, mine: Boolean): TextView {
        val t = currentTheme()
        val tv = TextView(this).apply {
            text = msg
            textSize = 15.5f
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            maxWidth = (resources.displayMetrics.widthPixels * 0.80f).toInt()
        }
        styleBubble(tv, mine, t)
        val lp = LinearLayout.LayoutParams(WRAP, WRAP).apply {
            gravity = if (mine) Gravity.END else Gravity.START
            setMargins(dp(8), dp(4), dp(8), dp(4))
        }
        bubbles.add(tv to mine)
        chatBox.addView(tv, lp)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return tv
    }

    // ---------- Awaaz (Voice & TTS) ----------

    private fun startListening() {
        val promptTxt = if (isFemale()) "${assistantName()} sun rahi hai..." else "${assistantName()} sun raha hai..."
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLang())
            putExtra(RecognizerIntent.EXTRA_PROMPT, promptTxt)
        }
        try {
            speechLauncher.launch(i)
        } catch (e: Exception) {
            convoMode = false
            addBubble("Phone par Google Speech service nahi mil rahi.", false)
        }
    }

    private fun toggleConvo() {
        convoMode = !convoMode
        if (convoMode) {
            status.text = "baat-cheet mode ON 🎧"
            startListening()
        } else {
            tts?.stop()
            orb.busy = false
            status.text = "baat-cheet mode band"
        }
    }

    private fun applyVoice() {
        val t = tts ?: return
        if (!ttsReady) return
        val loc = Locale.forLanguageTag(voiceLang())
        t.setLanguage(loc)
        t.setPitch(pitch())
        t.setSpeechRate(speed())
        val vn = prefs.getString("voiceName", "") ?: ""
        if (vn.isNotEmpty()) {
            try {
                t.voices.firstOrNull { it.name == vn }?.let { t.voice = it }
            } catch (_: Exception) {}
        }
    }

    private fun speak(text: String) {
        val t = tts
        if (t == null || !ttsReady) return
        val clean = text.replace(Regex("[\\p{So}*_#`]"), " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return
        orb.busy = true
        t.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "nova")
    }

    private fun sampleText(): String = when (voiceLang()) {
        "ur-PK" -> "السلام علیکم، میں ${assistantName()} ہوں۔"
        "hi-IN" -> "नमस्ते, मैं ${assistantName()} हूँ।"
        "pa-IN" -> "ਸਤ ਸ੍ਰੀ ਅਕਾਲ, ਮੈਂ ${assistantName()} ਹਾਂ।"
        else -> "Hello ${userName()}, I am ${assistantName()}."
    }

    private fun pickVoice() {
        val t = tts
        if (t == null || !ttsReady) {
            addBubble("Awaaz engine abhi taiyar nahi hai.", false)
            return
        }
        val lang = Locale.forLanguageTag(voiceLang()).language
        val allVoices = try {
            val matched = t.voices.filter { it.locale.language == lang }.sortedBy { it.name }
            if (matched.isNotEmpty()) matched else t.voices.sortedBy { it.locale.language }.take(30)
        } catch (_: Exception) {
            emptyList()
        }
        if (allVoices.isEmpty()) {
            addBubble("Phone TTS settings mein Google Text-to-Speech ki voices download karein.", false)
            return
        }
        val labels = allVoices.mapIndexed { i, v -> "${i + 1}. ${v.locale.displayLanguage} (${v.name.takeLast(14)})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Phone ki Awaaz Chuno")
            .setItems(labels) { _, which ->
                prefs.edit().putString("voiceName", allVoices[which].name).apply()
                applyVoice()
                speak(sampleText())
            }
            .setNegativeButton("Band", null)
            .show()
    }

    // ---------- Chat & Brain (Online + Offline) ----------

    private fun send() {
        val msg = input.text.toString().trim()
        if (msg.isEmpty()) return
        input.setText("")
        sendText(msg)
    }

    private fun sendText(msg: String) {
        if (msg.isEmpty() || busy) return
        tts?.stop()
        addBubble(msg, true)

        val key = prefs.getString("apiKey", "") ?: ""
        val useOffline = offlineOnly() || key.isBlank() || !isOnline()

        if (useOffline) {
            val offlineReply = runOfflineBrain(msg)
            val display = offlineReply.first
            val say = offlineReply.second ?: display
            addBubble(display, false)
            status.text = if (offlineOnly()) "offline mode" else "offline brain"
            if (speakOn()) speak(say)
            return
        }

        val customHit = matchTaughtRule(msg)
        if (customHit != null) {
            val processed = extractAndRunCommands(customHit)
            addBubble(processed, false)
            if (speakOn()) speak(processed)
            return
        }

        busy = true
        orb.busy = true
        status.text = if (isFemale()) "soch rahi hoon..." else "soch raha hoon..."
        val thinking = addBubble("...", false)
        if (history.length() >= 20) {
            history.remove(0)
            history.remove(0)
        }
        history.put(JSONObject().put("role", "user").put("text", msg))
        Thread {
            val result = try {
                callGemini(key)
            } catch (e: Exception) {
                "ERR:" + (e.message ?: e.toString())
            }
            runOnUiThread { handleReply(thinking, msg, result) }
        }.start()
    }

    private fun isOnline(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val cap = cm.getNetworkCapabilities(net) ?: return false
            cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    private fun systemPrompt(): String {
        val gPrompt = if (isFemale()) {
            "Tum ek ladki (fe
