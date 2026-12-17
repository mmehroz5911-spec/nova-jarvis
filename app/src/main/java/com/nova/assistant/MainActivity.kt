package com.nova.assistant

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
    }

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    internal val langs = arrayOf("ur-PK", "en-US", "pa-IN", "hi-IN")
    internal val langNames = arrayOf("Urdu", "English", "Punjabi", "Hindi")
    internal val genderNames = arrayOf("Ladki (Female)", "Ladka (Male)")
    internal val relationNames = arrayOf("Qareebi Dost (Best Friend)", "Bhai / Behen", "Dil ke Qareeb (Companion)", "Ustad (Wise Mentor)")
    internal val emotionNames = arrayOf("Kam (Seedha)", "Natural Insaan", "Boht Jazbaati & Caring")

    internal lateinit var prefs: SharedPreferences
    private lateinit var rootLayout: LinearLayout
    private lateinit var orb: OrbView
    private lateinit var nameView: TextView
    internal lateinit var status: TextView
    private lateinit var scroll: ScrollView
    private lateinit var chatBox: LinearLayout
    private lateinit var input: EditText
    private lateinit var sendBtn: TextView

    private val bubbles = mutableListOf<Pair<TextView, Boolean>>()
    private val history = JSONArray()
    private var busy = false
    private var convoMode = false
    internal var tts: TextToSpeech? = null
    internal var ttsReady = false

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

    internal val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val granted = res.values.count { it }
        addBubble("$granted permissions grant ho gayi! Ab aap mobile controls use kar sakte hain.", false)
    }

    internal fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    internal fun currentTheme(): ThemePalette = NovaThemes.list[prefs.getInt("themeIdx", 0).coerceIn(0, NovaThemes.list.lastIndex)]
    internal fun assistantName(): String = prefs.getString("name", "NOVA") ?: "NOVA"
    internal fun userName(): String = prefs.getString("userName", "Dost") ?: "Dost"
    internal fun voiceLang(): String = prefs.getString("voiceLang", "ur-PK") ?: "ur-PK"
    internal fun isFemale(): Boolean = prefs.getInt("gender", 0) == 0
    internal fun pitch(): Float = prefs.getFloat("pitchVal", if (isFemale()) 1.18f else 0.85f).coerceIn(0.6f, 1.5f)
    internal fun speed(): Float = prefs.getFloat("speedVal", 1.0f).coerceIn(0.6f, 1.5f)
    internal fun offlineOnly(): Boolean = prefs.getBoolean("offlineOnly", false)
    private fun speakOn(): Boolean = prefs.getBoolean("speak", true) || convoMode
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

        bar.addView(TextView(this).apply {
            text = "🎙"
            textSize = 25f
            setPadding(dp(10), dp(6), dp(6), dp(6))
            setOnClickListener { tts?.stop(); startListening() }
        })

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
            "Assalam-o-Alaikum ${userName()}! Main ${assistantName()} hoon, tumhari dost. ${if (hasKey) "Bolo ya likho!" else "Abhi Offline Brain ON hai — mobile commands aur offline baat kar sakte ho!"}"
        } else {
            "Assalam-o-Alaikum ${userName()}! Main ${assistantName()} hoon, tera dost. ${if (hasKey) "Bol ya likh!" else "Abhi Offline Brain ON hai — mobile commands aur offline baat chalegi!"}"
        }
        addBubble(greet, false)

        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onError(utteranceId: String?) { runOnUiThread { orb.busy = false } }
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

    internal fun applyTheme() {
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
        for ((tv, mine) in bubbles) styleBubble(tv, mine, t)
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

    internal fun addBubble(msg: String, mine: Boolean): TextView {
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

    private fun startListening() {
        val promptTxt = if (isFemale()) "${assistantName()} sun rahi hai..." else "${assistantName()} sun raha hai..."
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLang())
            putExtra(RecognizerIntent.EXTRA_PROMPT, promptTxt)
        }
        try {
            speechLauncher.launch(i)
        } catch (_: Exception) {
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

    internal fun applyVoice() {
        val t = tts ?: return
        if (!ttsReady) return
        t.setLanguage(Locale.forLanguageTag(voiceLang()))
        t.setPitch(pitch())
        t.setSpeechRate(speed())
        val vn = prefs.getString("voiceName", "") ?: ""
        if (vn.isNotEmpty()) {
            try { t.voices.firstOrNull { it.name == vn }?.let { t.voice = it } } catch (_: Exception) {}
        }
    }

    internal fun speak(text: String) {
        val t = tts
        if (t == null || !ttsReady) return
        val clean = text.replace(Regex("[\\p{So}*_#`]"), " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return
        orb.busy = true
        t.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "nova")
    }

    internal fun sampleText(): String = when (voiceLang()) {
        "ur-PK" -> "السلام علیکم، میں ${assistantName()} ہوں۔"
        "hi-IN" -> "नमस्ते, मैं ${assistantName()} हूँ।"
        "pa-IN" -> "ਸਤ ਸ੍ਰੀ ਅਕਾਲ, ਮੈਂ ${assistantName()} ਹਾਂ।"
        else -> "Hello ${userName()}, I am ${assistantName()}."
    }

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
        if (offlineOnly() || key.isBlank() || !isOnline()) {
            val off = runOfflineBrain(msg)
            addBubble(off.first, false)
            status.text = if (offlineOnly()) "offline mode" else "offline brain"
            if (speakOn()) speak(off.second ?: off.first)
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
            val result = try { callGemini(key) } catch (e: Exception) { "ERR:" + (e.message ?: e.toString()) }
            runOnUiThread { handleReply(thinking, msg, result) }
        }.start()
    }

    private fun isOnline(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            cm.getNetworkCapabilities(net)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } catch (_: Exception) { false }
    }

    private fun systemPrompt(): String {
        val gPrompt = if (isFemale()) {
            "Tum ek ladki (female) AI dost ho. Female Urdu grammar use karo ('main kar rahi hoon', 'tumhari dost'). Tum mein ladkiyon jesi narmi, care aur emotional ehsasat hain."
        } else {
            "Tum ek ladke (male) AI dost ho. Male Urdu grammar use karo ('main kar raha hoon', 'tera dost')."
        }
        val relPrompt = when (prefs.getInt("relation", 0)) {
            1 -> "Tumhara rishta sage Bhai/Behen jesa pyar wala hai."
            2 -> "Tum dil ke boht qareeb companion ho — boht care aur apnapan se baat karo."
            3 -> "Tum ek samajhdar Ustad aur Mentor ho."
            else -> "Tum sab se qareebi aur pakke dost ho."
        }
        val level = when (prefs.getInt("emotion", 1)) {
            0 -> "seedha aur shaant"
            2 -> "kaafi jazbaati, caring aur expressive"
            else -> "natural insaan jesa dostana"
        }
        val mem = loadMemory()
        val memText = if (mem.isEmpty()) "Abhi kuch yaad nahi." else mem.joinToString("\n") { "- $it" }
        val taught = loadTaught()
        val taughtText = if (taught.isEmpty()) "" else "\nSikhayi baatein:\n" + taught.joinToString("\n") { "- ${it.first} -> ${it.second}" }
        val script = when (voiceLang()) {
            "ur-PK" -> "Urdu (Nastaliq)"; "hi-IN" -> "Hindi (Devanagari)"; "pa-IN" -> "Punjabi (Gurmukhi)"; else -> ""
        }
        val voiceLine = if (speakOn() && script.isNotEmpty()) "Alag line par [BOL: ...] mein wahi jawab $script likhai mein do (no emoji)." else ""

        return """
Tum "${assistantName()}" ho, user ka naam "${userName()}" hai.
$gPrompt $relPrompt Jazbaat: $level.
Roman Urdu/Hindi/English mein chhote aur dil se jawab do (1-4 jumle). Sahi aur galat ka farq batao aur acha mashwara do.
Yaad baatein:
$memText$taughtText
Commands: [CMD: TORCH_ON], [CMD: TORCH_OFF], [CMD: OPEN_APP name], [CMD: CALL number], [CMD: SMS num|msg], [CMD: WHATSAPP num|msg], [CMD: VOLUME_UP], [CMD: VOLUME_DOWN], [CMD: VOLUME_MAX], [CMD: VOLUME_MUTE], [CMD: ALARM HH:MM], [CMD: TIMER sec], [CMD: WIFI], [CMD: BLUETOOTH], [CMD: BRIGHTNESS], [CMD: SETTINGS], [CMD: BACK], [CMD: HOME], [CMD: NOTIFICATIONS], [CMD: SCREENSHOT], [CMD: LOCK].
Agar nayi ahem baat ho to [YAAD: baat] likho. $voiceLine
Aakhir mein likho: [MOOD: khush] ya [MOOD: udaas] ya [MOOD: pareshan] ya [MOOD: shaant] ya [MOOD: josh]
""".trimIndent()
    }

    private fun callGemini(key: String): String {
        val model = prefs.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        val contents = JSONArray()
        for (i in 0 until history.length()) {
            val h = history.getJSONObject(i)
            contents.put(JSONObject().put("role", h.getString("role")).put("parts", JSONArray().put(JSONObject().put("text", h.getString("text")))))
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt()))))
            .put("contents", contents)

        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("x-goog-api-key", key)
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) return "ERR:HTTP $code ${text.take(250)}"

        val parts = JSONObject(text).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val p = parts.getJSONObject(i)
            if (!p.optBoolean("thought", false) && p.has("text")) sb.append(p.getString("text"))
        }
        return sb.toString().trim()
    }

    private fun handleReply(bubble: TextView, originalMsg: String, result: String) {
        busy = false
        orb.busy = false
        if (result.startsWith("ERR:")) {
            if (history.length() > 0) history.remove(history.length() - 1)
            val off = runOfflineBrain(originalMsg)
            bubble.text = off.first + "\n\n(Offline fallback)"
            status.text = "offline fallback"
            if (speakOn()) speak(off.second ?: off.first)
            return
        }

        val bolRe = Regex("\\[BOL:\\s*(.+?)\\]", RegexOption.DOT_MATCHES_ALL)
        val yaadRe = Regex("\\[YAAD:\\s*(.+?)\\]")
        val moodRe = Regex("\\[MOOD:\\s*(.+?)\\]")
        val cmdRe = Regex("\\[CMD:\\s*(.+?)\\]")

        val speech = bolRe.find(result)?.groupValues?.get(1)?.trim()
        if (prefs.getBoolean("autoMem", true)) {
            yaadRe.findAll(result).forEach { saveMemory(it.groupValues[1].trim()) }
        }
        val mood = moodRe.find(result)?.groupValues?.get(1)?.trim()?.lowercase()
        val cmdLogs = mutableListOf<String>()
        cmdRe.findAll(result).forEach {
            val res = executeCommand(it.groupValues[1].trim())
            if (!res.isNullOrBlank()) cmdLogs.add(res)
        }

        var clean = result.replace(bolRe, "").replace(yaadRe, "").replace(moodRe, "").replace(cmdRe, "")
            .replace(Regex("\\n{3,}"), "\n\n").trim()
        if (cmdLogs.isNotEmpty()) clean = (if (clean.isNotEmpty()) "$clean\n" else "") + cmdLogs.joinToString("\n")

        history.put(JSONObject().put("role", "model").put("text", clean))
        bubble.text = clean
        status.text = when (mood) {
            "khush" -> "khush 😊"; "udaas" -> "udaas 😔"; "pareshan" -> "pareshan 😟"; "josh" -> "josh mein 🔥"; else -> "shaant ✨"
        }
        if (speakOn()) speak(speech ?: clean)
    }
}
