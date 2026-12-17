package com.nova.assistant

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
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
    internal val displayModeNames = arrayOf("👩 Face & Claude Voice", "💬 WhatsApp Style", "🔍 Google Hub Style", "✨ Classic Neon")

    internal lateinit var prefs: SharedPreferences
    private lateinit var rootLayout: LinearLayout
    private lateinit var orb: OrbView
    private lateinit var nameView: TextView
    internal lateinit var status: TextView
    private lateinit var facePanel: LinearLayout
    private lateinit var faceView: HumanFaceView
    private lateinit var faceCaption: TextView
    private lateinit var claudeMicBtn: TextView
    private lateinit var googleBar: HorizontalScrollView
    private lateinit var scroll: ScrollView
    private lateinit var chatBox: LinearLayout
    private lateinit var bar: LinearLayout
    private lateinit var input: EditText
    private lateinit var sendBtn: TextView

    private val bubbles = mutableListOf<Pair<TextView, Boolean>>()
    private val history = JSONArray()
    private var busy = false
    private var convoMode = false
    internal var tts: TextToSpeech? = null
    internal var ttsReady = false
    private var previewPlayer: MediaPlayer? = null

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        faceView.listening = false
        val spoken = if (res.resultCode == RESULT_OK) {
            res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        } else null
        if (spoken.isNullOrBlank()) {
            if (convoMode) {
                convoMode = false
                status.text = "voice band"
            }
        } else {
            sendText(spoken)
        }
    }

    internal val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val granted = res.values.count { it }
        addBubble("✅ $granted permissions grant ho gayi! Ab Call, SMS, Battery alerts aur controls kaam karenge.", false)
    }

    internal val audioLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            prefs.edit().putString("uploadedVoiceUri", uri.toString()).apply()
            addBubble("🎵 Insan ki awaaz upload ho gayi! Settings mein '▶ Upload ki Hui Awaaz Sunein' se test karein.", false)
        }
    }

    internal fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    internal fun currentTheme(): ThemePalette = NovaThemes.list[prefs.getInt("themeIdx", 0).coerceIn(0, NovaThemes.list.lastIndex)]
    internal fun displayMode(): Int = prefs.getInt("displayMode", 0).coerceIn(0, 3)
    internal fun assistantName(): String = prefs.getString("name", "NOVA") ?: "NOVA"
    internal fun userName(): String = prefs.getString("userName", "Mehroz") ?: "Mehroz"
    internal fun userIsMale(): Boolean = prefs.getInt("userGender", 0) == 0
    internal fun honorific(): String = if (userIsMale()) "Sir" else "Ma'am"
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
            setPadding(dp(8), dp(6), dp(6), dp(6))
        }
        orb = OrbView(this)
        header.addView(orb, LinearLayout.LayoutParams(dp(48), dp(48)))

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        nameView = TextView(this).apply { text = assistantName(); textSize = 21f; typeface = Typeface.DEFAULT_BOLD }
        status = TextView(this).apply { text = "online • taiyar"; textSize = 11.5f }
        titleBox.addView(nameView)
        titleBox.addView(status)
        header.addView(titleBox, LinearLayout.LayoutParams(0, WRAP, 1f))

        header.addView(iconBtn("🎭") { cycleDisplay() })
        header.addView(iconBtn("📱") { showControls() })
        header.addView(iconBtn("🗣") { toggleConvo() })
        header.addView(iconBtn("🧠") { showMemory() })
        header.addView(iconBtn("⚙️") { showSettings() })
        rootLayout.addView(header)

        // Display 0: Animated Human Face + Claude Voice UI
        facePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        faceView = HumanFaceView(this)
        facePanel.addView(faceView, LinearLayout.LayoutParams(dp(230), dp(230)))
        faceCaption = TextView(this).apply {
            text = "Assalam-o-Alaikum ${honorific()} ${userName()}! Neeche mic daba kar mujhse voice par baat karein."
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(14))
        }
        facePanel.addView(faceCaption)
        claudeMicBtn = TextView(this).apply {
            text = "🎙  Baat Karne ke Liye Tap Karein"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(14), dp(24), dp(14))
            setOnClickListener {
                convoMode = true
                tts?.stop()
                startListening()
            }
        }
        facePanel.addView(claudeMicBtn)
        facePanel.addView(TextView(this).apply {
            text = "💬 Chat / WhatsApp / Google View par jayein"
            textSize = 13f
            setTextColor(Color.parseColor("#B0BEC5"))
            setPadding(dp(12), dp(12), dp(12), dp(4))
            setOnClickListener {
                prefs.edit().putInt("displayMode", 1).apply()
                applyDisplayMode()
                applyTheme()
            }
        })
        rootLayout.addView(facePanel, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // Display 2: Google Hub Quick Chips
        googleBar = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), dp(4), dp(10), dp(6))
        }
        val quickChips = listOf(
            "🔦 Torch" to "torch on karo",
            "🔋 Battery" to "battery kitni hai",
            "⏰ Alarm" to "alarm lagao 7",
            "💬 WhatsApp" to "whatsapp kholo",
            "📞 Dial" to "open phone",
            "🕒 Time" to "time kya hua"
        )
        for ((lbl, cmd) in quickChips) {
            chipRow.addView(TextView(this).apply {
                text = lbl
                textSize = 13.5f
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(7), dp(12), dp(7))
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.parseColor("#22263A"))
                    setStroke(dp(1), Color.parseColor("#44FFFFFF"))
                }
                layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(0, 0, dp(8), 0) }
                setOnClickListener { sendText(cmd) }
            })
        }
        googleBar.addView(chipRow)
        rootLayout.addView(googleBar)

        scroll = ScrollView(this)
        chatBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        scroll.addView(chatBox)
        rootLayout.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(6), dp(8))
        }
        input = EditText(this).apply {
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
        applyDisplayMode()
        applyTheme()

        addBubble("Assalam-o-Alaikum ${honorific()} ${userName()}! Main ${assistantName()} hoon — Sir Mehroz ki personal AI assistant. Upar 🎭 se display change karein ya 📱 se Call/SMS/Battery alerts ON karein!", false)

        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onError(utteranceId: String?) { runOnUiThread { orb.busy = false; faceView.speaking = false } }
                    override fun onDone(utteranceId: String?) {
                        runOnUiThread {
                            orb.busy = false
                            faceView.speaking = false
                            if (convoMode && !busy) startListening()
                        }
                    }
                })
                applyVoice()
            }
        }
        startMonitors()
    }

    override fun onDestroy() {
        stopMonitors()
        previewPlayer?.release()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    private fun cycleDisplay() {
        val next = (displayMode() + 1) % 4
        prefs.edit().putInt("displayMode", next).apply()
        applyDisplayMode()
        applyTheme()
        status.text = displayModeNames[next]
    }

    internal fun applyDisplayMode() {
        val mode = displayMode()
        facePanel.visibility = if (mode == 0) View.VISIBLE else View.GONE
        scroll.visibility = if (mode == 0) View.GONE else View.VISIBLE
        googleBar.visibility = if (mode == 2) View.VISIBLE else View.GONE
        bar.visibility = if (mode == 0) View.GONE else View.VISIBLE
        input.hint = when (mode) {
            1 -> "Message likho..."
            2 -> "Google ki tarah kuch bhi poocho..."
            else -> "${assistantName()} se baat karo..."
        }
    }

    internal fun applyTheme() {
        val mode = displayMode()
        val t = currentTheme()
        val bg = if (mode == 1) Color.parseColor("#0B141A") else if (mode == 2) Color.parseColor("#111318") else t.bg
        window.statusBarColor = bg
        window.navigationBarColor = bg
        rootLayout.setBackgroundColor(bg)
        orb.color = if (mode == 1) Color.parseColor("#00A884") else t.primary
        faceView.primaryColor = t.primary
        faceView.secondaryColor = t.secondary
        faceView.isFemale = isFemale()
        nameView.text = assistantName()
        nameView.setTextColor(if (mode == 1) Color.parseColor("#E9EDEF") else t.primary)
        nameView.setShadowLayer(if (mode == 3 || mode == 0) 18f else 0f, 0f, 0f, t.primary)
        status.setTextColor(if (mode == 1) Color.parseColor("#00A884") else t.secondary)
        claudeMicBtn.background = GradientDrawable().apply {
            cornerRadius = dp(32).toFloat()
            setColor(tintAlpha(t.secondary, 85))
            setStroke(dp(2), t.primary)
        }
        input.background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(if (mode == 1) Color.parseColor("#1F2C34") else tintAlpha(t.primary, 22))
            setStroke(dp(if (mode == 1) 1 else 2), if (mode == 1) Color.parseColor("#2A3942") else t.primary)
        }
        sendBtn.setTextColor(if (mode == 1) Color.parseColor("#00A884") else t.secondary)
        for ((tv, mine) in bubbles) styleBubble(tv, mine, t)
    }

    private fun styleBubble(tv: TextView, mine: Boolean, t: ThemePalette) {
        val mode = displayMode()
        if (mode == 1) {
            tv.background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor(if (mine) "#005C4B" else "#202C33"))
            }
        } else {
            val c = if (mine) t.secondary else t.primary
            tv.background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(tintAlpha(c, 45))
                setStroke(dp(1), c)
            }
        }
    }

    private fun iconBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 20f
        setPadding(dp(5), dp(6), dp(5), dp(6))
        setOnClickListener { onClick() }
    }

    internal fun addBubble(msg: String, mine: Boolean): TextView {
        val displayTxt = if (displayMode() == 1 && msg != "...") {
            val tm = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            "$msg  ($tm)"
        } else msg
        val tv = TextView(this).apply {
            text = displayTxt
            textSize = 15.5f
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            maxWidth = (resources.displayMetrics.widthPixels * 0.80f).toInt()
        }
        styleBubble(tv, mine, currentTheme())
        val lp = LinearLayout.LayoutParams(WRAP, WRAP).apply {
            gravity = if (mine) Gravity.END else Gravity.START
            setMargins(dp(8), dp(4), dp(8), dp(4))
        }
        bubbles.add(tv to mine)
        chatBox.addView(tv, lp)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        if (!mine && msg != "...") faceCaption.text = msg
        return tv
    }

    internal fun onSystemAlert(msg: String) {
        addBubble(msg, false)
        speak(msg)
    }

    private fun startListening() {
        faceView.listening = true
        status.text = "sun rahi hoon..."
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLang())
            putExtra(RecognizerIntent.EXTRA_PROMPT, if (isFemale()) "${assistantName()} sun rahi hai..." else "${assistantName()} sun raha hai...")
        }
        try {
            speechLauncher.launch(i)
        } catch (_: Exception) {
            faceView.listening = false
            convoMode = false
            addBubble("Phone par Google Speech service nahi mil rahi.", false)
        }
    }

    private fun toggleConvo() {
        convoMode = !convoMode
        if (convoMode) {
            prefs.edit().putInt("displayMode", 0).apply()
            applyDisplayMode()
            applyTheme()
            status.text = "live voice ON 🎧"
            startListening()
        } else {
            tts?.stop()
            orb.busy = false
            faceView.speaking = false
            faceView.listening = false
            status.text = "voice band"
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

    internal fun previewUploadedVoice() {
        val u = prefs.getString("uploadedVoiceUri", "") ?: ""
        if (u.isEmpty()) return
        try {
            previewPlayer?.release()
            previewPlayer = MediaPlayer().apply {
                setDataSource(this@MainActivity, Uri.parse(u))
                setOnCompletionListener { faceView.speaking = false }
                prepare()
                faceView.speaking = true
                start()
            }
        } catch (_: Exception) {
            addBubble("Uploaded audio file play nahi ho saki.", false)
        }
    }

    internal fun speak(text: String) {
        val clean = text.replace(Regex("[\\p{So}*_#`]"), " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return
        val elKey = prefs.getString("elKey", "") ?: ""
        val elId = prefs.getString("elVoiceId", "") ?: ""
        if (elKey.isNotBlank() && elId.isNotBlank() && isOnline()) {
            orb.busy = true
            faceView.speaking = true
            playElevenLabsVoice(clean, elKey, elId,
                onDone = {
                    orb.busy = false; faceView.speaking = false
                    if (convoMode && !busy) startListening()
                },
                onFallback = { speakWithTts(clean) }
            )
        } else {
            speakWithTts(clean)
        }
 
