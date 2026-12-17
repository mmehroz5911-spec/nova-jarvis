package com.nova.assistant

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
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
import androidx.core.content.ContextCompat
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object { const val DEFAULT_MODEL = "gemini-3.5-flash-lite" }

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    internal val langs = arrayOf("ur-PK", "en-US", "pa-IN", "hi-IN")
    internal val langNames = arrayOf("Urdu", "English", "Punjabi", "Hindi")
    internal val genderNames = arrayOf("Ladki (Female)", "Ladka (Male)")
    internal val relationNames = arrayOf("Qareebi Dost (Best Friend)", "Bhai / Behen", "Dil ke Qareeb (Companion)", "Ustad (Wise Mentor)")
    internal val emotionNames = arrayOf("Kam (Seedha)", "Natural Insaan", "Boht Jazbaati & Caring")

    internal lateinit var prefs: SharedPreferences
    private lateinit var rootLayout: LinearLayout
    internal lateinit var orb: OrbView
    private lateinit var nameView: TextView
    internal lateinit var status: TextView
    private val tabBtns = mutableListOf<TextView>()

    private lateinit var facePanel: LinearLayout
    internal lateinit var faceView: ClaudeStageView
    internal lateinit var faceCaption: TextView
    private lateinit var claudeMicBtn: TextView

    private lateinit var hubGrid: LinearLayout
    private val hubCards = mutableListOf<LinearLayout>()
    private lateinit var scroll: ScrollView
    private lateinit var chatBox: LinearLayout
    private lateinit var bar: LinearLayout
    internal lateinit var input: EditText
    private lateinit var sendBtn: TextView

    private val bubbles = mutableListOf<Pair<TextView, Boolean>>()
    internal val history = JSONArray()
    internal var busy = false
    private var convoMode = false
    internal var tts: TextToSpeech? = null
    internal var ttsReady = false
    private var speechRec: SpeechRecognizer? = null
    private var previewPlayer: MediaPlayer? = null

    private val micPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startInAppListening() else addBubble("Mic use karne ke liye Audio permission allow karein.", false)
    }

    internal val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        addBubble("✅ ${res.values.count { it }} permissions grant ho gayi!", false)
    }

    internal val photoLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            prefs.edit().putString("avatarUri", uri.toString()).apply()
            faceView.avatarBitmap = loadAvatarBitmap(uri.toString())
            addBubble("🖼️ Real Girl Photo lag gayi!", false)
        }
    }

    internal val audioLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            prefs.edit().putString("uploadedVoiceUri", uri.toString()).apply()
            addBubble("🎵 Awaaz upload ho gayi!", false)
        }
    }

    internal fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    internal fun currentTheme(): ThemePalette = NovaThemes.list[prefs.getInt("themeIdx", 0).coerceIn(0, NovaThemes.list.lastIndex)]
    internal fun displayMode(): Int = prefs.getInt("displayMode", 0).coerceIn(0, 2)
    internal fun assistantName(): String = prefs.getString("name", "NOVA") ?: "NOVA"
    internal fun userName(): String = prefs.getString("userName", "Mehroz") ?: "Mehroz"
    internal fun userIsMale(): Boolean = prefs.getInt("userGender", 0) == 0
    internal fun honorific(): String = if (userIsMale()) "Sir" else "Ma'am"
    internal fun voiceLang(): String = prefs.getString("voiceLang", "ur-PK") ?: "ur-PK"
    internal fun isFemale(): Boolean = prefs.getInt("gender", 0) == 0
    internal fun pitch(): Float = prefs.getFloat("pitchVal", if (isFemale()) 1.18f else 0.85f).coerceIn(0.6f, 1.5f)
    internal fun speed(): Float = prefs.getFloat("speedVal", 1.0f).coerceIn(0.6f, 1.5f)
    internal fun offlineOnly(): Boolean = prefs.getBoolean("offlineOnly", false)
    internal fun speakOn(): Boolean = prefs.getBoolean("speak", true) || convoMode
    private fun tintAlpha(c: Int, alpha: Int): Int = (c and 0x00FFFFFF) or (alpha shl 24)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("nova", MODE_PRIVATE)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        rootLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(8), dp(8), dp(4)) }
        orb = OrbView(this)
        header.addView(orb, LinearLayout.LayoutParams(dp(44), dp(44)))
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, 0, 0) }
        nameView = TextView(this).apply { text = assistantName(); textSize = 20f; typeface = Typeface.DEFAULT_BOLD }
        status = TextView(this).apply { text = "online • taiyar"; textSize = 11.5f }
        titleBox.addView(nameView); titleBox.addView(status)
        header.addView(titleBox, LinearLayout.LayoutParams(0, WRAP, 1f))
        header.addView(iconBtn("📱") { showControls() })
        header.addView(iconBtn("🧠") { showMemory() })
        header.addView(iconBtn("⚙️") { showSettings() })
        rootLayout.addView(header)

        // 3 Top Tabs (Voice | Chat | Google Hub)
        val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(10), dp(4), dp(10), dp(6)) }
        listOf("🎙 Voice", "💬 Chat", "✨ Hub").forEachIndexed { idx, title ->
            val tb = TextView(this).apply {
                text = title; textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), dp(8))
                setOnClickListener { switchTab(idx) }
            }
            tabBtns.add(tb)
            tabRow.addView(tb, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        rootLayout.addView(tabRow)

        // Tab 0: Claude Voice + Real Girl Photo Stage
        facePanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(16), dp(8), dp(16), dp(8)) }
        faceView = ClaudeStageView(this).apply {
            avatarBitmap = loadAvatarBitmap(prefs.getString("avatarUri", "") ?: "")
            setOnClickListener { photoLauncher.launch(arrayOf("image/*")) }
        }
        facePanel.addView(faceView, LinearLayout.LayoutParams(dp(230), dp(230)))
        facePanel.addView(TextView(this).apply {
            text = "🖼️ Photo par tap karke Real Girl / PUBG Photo lagayein"
            textSize = 12f; setTextColor(Color.parseColor("#CBD5E1")); setPadding(0, dp(4), 0, dp(6))
            setOnClickListener { photoLauncher.launch(arrayOf("image/*")) }
        })
        faceCaption = TextView(this).apply {
            text = "Assalam-o-Alaikum ${honorific()} ${userName()}! Neeche tap karein aur app ke andar hi voice par baat karein."
            textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(dp(10), dp(6), dp(10), dp(14))
        }
        facePanel.addView(faceCaption)
        claudeMicBtn = TextView(this).apply {
            text = "🎙  Tap & Talk (Claude Mode)"
            textSize = 16f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(dp(26), dp(14), dp(26), dp(14))
            setOnClickListener { toggleVoiceMic() }
        }
        facePanel.addView(claudeMicBtn)
        rootLayout.addView(facePanel, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // Tab 2: Google AI / Play Style Rich Cards Hub
        hubGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(2), dp(10), dp(6)) }
        val cardItems = listOf(
            listOf("🔋 Battery Check" to "battery kitni hai", "🔦 Flashlight ON" to "torch on karo"),
            listOf("💬 WhatsApp Kholo" to "whatsapp kholo", "⏰ Alarm 7 AM" to "alarm lagao 7"),
            listOf("🕒 Waqt aur Date" to "time kya hua", "📸 Screenshot" to "screenshot lo")
        )
        for (pair in cardItems) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((lbl, cmd) in pair) {
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(10), dp(14), dp(10), dp(14))
                    addView(TextView(this@MainActivity).apply { text = lbl; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER })
                    setOnClickListener { sendText(cmd) }
                }
                hubCards.add(card)
                row.addView(card, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            hubGrid.addView(row)
        }
        rootLayout.addView(hubGrid)

        scroll = ScrollView(this)
        chatBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(8)) }
        scroll.addView(chatBox)
        rootLayout.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(6), dp(6), dp(8)) }
        input = EditText(this).apply { setHintTextColor(Color.parseColor("#B0BEC5")); setTextColor(Color.WHITE); maxLines = 4; setPadding(dp(16), dp(10), dp(16), dp(10)) }
        bar.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(TextView(this).apply { text = "🎙"; textSize = 24f; setPadding(dp(10), dp(6), dp(6), dp(6)); setOnClickListener { tts?.stop(); startInAppListening() } })
        sendBtn = TextView(this).apply { text = "➤"; textSize = 24f; setPadding(dp(8), dp(6), dp(8), dp(6)); setOnClickListener { send() } }
        bar.addView(sendBtn)
        rootLayout.addView(bar)

        setContentView(rootLayout)
        applyDisplayMode(); applyTheme()
        addBubble("Assalam-o-Alaikum ${honorific()} ${userName()}! Main ${assistantName()} hoon — Sir Mehroz ki AI. Upar Tabs se Voice, Chat ya Google Hub chunein!", false)

        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onError(utteranceId: String?) { runOnUiThread { orb.busy = false; faceView.speaking = false } }
                    override fun onDone(utteranceId: String?) {
                        runOnUiThread { orb.busy = false; faceView.speaking = false; if (convoMode && !busy) startInAppListening() }
                    }
                })
                applyVoice()
            }
        }
        startMonitors()
    }

    override fun onDestroy() {
        stopMonitors(); speechRec?.destroy(); previewPlayer?.release(); tts?.stop(); tts?.shutdown(); super.onDestroy()
    }

    private fun switchTab(idx: Int) {
        prefs.edit().putInt("displayMode", idx).apply()
        applyDisplayMode(); applyTheme()
    }

    internal fun applyDisplayMode() {
        val mode = displayMode()
        facePanel.visibility = if (mode == 0) View.VISIBLE else View.GONE
        hubGrid.visibility = if (mode == 2) View.VISIBLE else View.GONE
        scroll.visibility = if (mode == 0) View.GONE else View.VISIBLE
        bar.visibility = if (mode == 0) View.GONE else View.VISIBLE
        input.hint = if (mode == 2) "Google AI ki tarah kuch bhi poocho..." else "${assistantName()} se baat karo..."
    }

    internal fun applyTheme() {
        val mode = displayMode(); val t = currentTheme()
        window.statusBarColor = t.bgTop; window.navigationBarColor = t.bgBot
        rootLayout.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(t.bgTop, t.bgBot))
        orb.color = t.primary; faceView.primaryColor = t.primary; faceView.secondaryColor = t.secondary
        nameView.text = assistantName(); nameView.setTextColor(Color.WHITE)
        status.setTextColor(t.primary)

        tabBtns.forEachIndexed { idx, tb ->
            val active = idx == mode
            tb.setTextColor(if (active) Color.WHITE else Color.parseColor("#B0BEC5"))
            tb.background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(if (active) tintAlpha(t.primary, 90) else tintAlpha(t.cardBg, 140))
                setStroke(dp(1), if (active) t.primary else Color.parseColor("#33FFFFFF"))
            }
        }
        hubCards.forEach { card ->
            card.background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat(); setColor(t.cardBg); setStroke(dp(1), tintAlpha(t.primary, 130))
            }
        }
        claudeMicBtn.background = GradientDrawable().apply {
            cornerRadius = dp(32).toFloat(); setColor(tintAlpha(t.secondary, 110)); setStroke(dp(2), t.primary)
        }
        input.background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat(); setColor(t.cardBg); setStroke(dp(1), tintAlpha(t.primary, 160))
        }
        sendBtn.setTextColor(t.primary)
        for ((tv, mine) in bubbles) styleBubble(tv, mine, t)
    }

    private fun styleBubble(tv: TextView, mine: Boolean, t: ThemePalette) {
        val c = if (mine) t.secondary else t.primary
        tv.background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat(); setColor(if (mine) tintAlpha(t.secondary, 80) else t.cardBg); setStroke(dp(1), tintAlpha(c, 150))
        }
    }

    private fun iconBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label; textSize = 20f; setPadding(dp(5), dp(6), dp(5), dp(6)); setOnClickListener { onClick() }
    }

    internal fun addBubble(msg: String, mine: Boolean): TextView {
        val tm = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        val txt = if (msg == "...") msg else "$msg  ($tm)"
        val tv = TextView(this).apply {
            text = txt; textSize = 15.5f; setTextColor(Color.WHITE); setPadding(dp(14), dp(10), dp(14), dp(10))
            maxWidth = (resources.displayMetrics.widthPixels * 0.80f).toInt()
        }
        styleBubble(tv, mine, currentTheme())
        val lp = LinearLayout.LayoutParams(WRAP, WRAP).apply { gravity = if (mine) Gravity.END else Gravity.START; setMargins(dp(8), dp(4), dp(8), dp(4)) }
        bubbles.add(tv to mine); chatBox.addView(tv, lp); scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        if (!mine && msg != "...") faceCaption.text = msg
        return tv
    }

    internal fun onSystemAlert(msg: String) { addBubble(msg, false); speak(msg) }

    private fun toggleVoiceMic() {
        if (faceView.listening) {
            convoMode = false; speechRec?.stopListening(); faceView.listening = false
            claudeMicBtn.text = "🎙  Tap & Talk (Claude Mode)"; status.text = "voice ruki"
        } else {
            convoMode = true; tts?.stop(); startInAppListening()
        }
    }

    private fun startInAppListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            addBubble("Is phone par offline/Google speech engine missing hai.", false); return
        }
        speechRec?.destroy()
        speechRec = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    faceView.listening = true; status.text = "sun rahi hoon..."; claudeMicBtn.text = "🔴 Sun rahi hoon... (Tap to Stop)"
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) { faceView.voiceLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { faceView.listening = false; faceView.voiceLevel = 0f; claudeMicBtn.text = "🎙  Tap & Talk (Claude Mode)" }
                override fun onError(error: Int) {
                    faceView.listening = false; faceView.voiceLevel = 0f; claudeMicBtn.text = "🎙  Tap & Talk (Claude Mode)"
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) status.text = "dubara mic dabayein"
                }
                override fun onPartialResults(partial: Bundle?) {
                    val p = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!p.isNullOrBlank()) faceCaption.text = p
                }
                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    faceView.listening = false; faceView.voiceLevel = 0f
                    if (!spoken.isNullOrBlank()) sendText(spoken)
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLang())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        speechRec?.startListening(intent)
    }

    internal fun applyVoice() {
        val t = tts ?: return
        if (!ttsReady) return
        t.setLanguage(Locale.forLanguageTag(voiceLang())); t.setPitch(pitch()); t.setSpeechRate(speed())
        val vn = prefs.getString("voiceName", "") ?: ""
        if (vn.isNotEmpty()) try { t.voices.firstOrNull { it.name == vn }?.let { t.voice = it } } catch (_: Exception) {}
    }

    internal fun previewUploadedVoice() {
        val u = prefs.getString("uploadedVoiceUri", "") ?: ""
        if (u.isEmpty()) return
        try {
            previewPlayer?.release()
            previewPlayer = MediaPlayer().apply {
                setD
