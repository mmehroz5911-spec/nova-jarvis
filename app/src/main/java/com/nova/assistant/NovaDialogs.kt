package com.nova.assistant

import android.Manifest
import android.content.Intent
import android.graphics.Typeface
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal fun MainActivity.pickVoice() {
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
        addBubble("Phone TTS settings mein Google Text-to-Speech voices download karein.", false)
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

internal fun MainActivity.showControls() {
    val act = this
    val box = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(12), dp(18), dp(8))
    }

    val accOn = NovaAccessibilityService.instance != null
    box.addView(Button(act).apply {
        text = if (accOn) "✅ Screen Control Service: ON" else "⚠️ Screen Control Service OFF — Tap to ON"
        setOnClickListener { act.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    })

    box.addView(Button(act).apply {
        text = "🔐 Mic / Call / SMS / Camera Permissions Dein"
        setOnClickListener {
            permLauncher.launch(arrayOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.CALL_PHONE,
                Manifest.permission.SEND_SMS,
                Manifest.permission.CAMERA
            ))
        }
    })

    val controls = listOf(
        "ctrl_calls" to "📞 Phone Calls (Call milana)",
        "ctrl_sms" to "💬 SMS aur WhatsApp",
        "ctrl_apps" to "🚀 Koi bhi App Kholna",
        "ctrl_torch" to "🔦 Flashlight ON / OFF",
        "ctrl_volume" to "🔊 Volume aur Sound Control",
        "ctrl_alarm" to "⏰ Alarms aur Timers",
        "ctrl_settings" to "⚙️ Wi-Fi, Bluetooth & Settings",
        "ctrl_screen" to "📲 Screen Control (Back/Home/Screenshot/Lock)"
    )

    val switches = mutableMapOf<String, Switch>()
    for ((key, title) in controls) {
        val sw = Switch(act).apply {
            text = title
            isChecked = ctrlOn(key)
            setPadding(0, dp(8), 0, dp(8))
        }
        switches[key] = sw
        box.addView(sw)
    }

    AlertDialog.Builder(act)
        .setTitle("📱 All Mobile Control (Alag Toggles)")
        .setView(ScrollView(act).apply { addView(box) })
        .setPositiveButton("Save") { _, _ ->
            val ed = prefs.edit()
            switches.forEach { (k, s) -> ed.putBoolean(k, s.isChecked) }
            ed.apply()
            addBubble("📱 Mobile Control settings save ho gayi!", false)
        }
        .setNegativeButton("Band", null)
        .show()
}

internal fun MainActivity.showMemory() {
    val act = this
    val mem = loadMemory()
    val taught = loadTaught()

    val box = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(12), dp(18), dp(8))
    }

    box.addView(Switch(act).apply {
        text = "🧠 Auto-Memory (Zaroori baatein khud yaad rakhe)"
        isChecked = prefs.getBoolean("autoMem", true)
        setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("autoMem", checked).apply() }
    })

    box.addView(Button(act).apply {
        text = "➕ Nayi Cheez Sikhayein / Command Add Karein"
        setOnClickListener { showTeachDialog(null) }
    })

    box.addView(Button(act).apply {
        text = "📝 Nayi Memory Likh Kar Save Karein"
        setOnClickListener {
            val et = EditText(act).apply { hint = "Jaise: Mera naam Ali hai" }
            AlertDialog.Builder(act)
                .setTitle("Memory Add Karein")
                .setView(et)
                .setPositiveButton("Save") { _, _ ->
                    val t = et.text.toString().trim()
                    if (t.isNotEmpty()) { saveMemory(t); showMemory() }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    })

    if (taught.isNotEmpty()) {
        box.addView(dlgLabel("📚 Sikhayi Hui Baatein (Tap = Edit/Delete):"))
        taught.forEachIndexed { idx, (q, a) ->
            box.addView(TextView(act).apply {
                text = "• Jab kahoon: \"$q\"\n   Jawab: $a"
                setPadding(dp(4), dp(6), dp(4), dp(6))
                setOnClickListener { showTeachDialog(idx) }
            })
        }
    }

    box.addView(dlgLabel("💭 Yaad Rakhi Hui Baatein (${mem.size}) — Tap = Delete:"))
    if (mem.isEmpty()) {
        box.addView(TextView(act).apply { text = "Abhi koi memory nahi hai."; setPadding(0, dp(4), 0, dp(8)) })
    } else {
        mem.forEachIndexed { idx, m ->
            box.addView(TextView(act).apply {
                text = "• $m"
                setPadding(dp(4), dp(6), dp(4), dp(6))
                setOnClickListener {
                    AlertDialog.Builder(act)
                        .setTitle("Memory Delete Karein?")
                        .setMessage(m)
                        .setPositiveButton("Delete") { _, _ ->
                            mem.removeAt(idx)
                            prefs.edit().putString("memories", JSONArray(mem).toString()).apply()
                            showMemory()
                        }
                        .setNegativeButton("Rehne Do", null)
                        .show()
                }
            })
        }
    }

    AlertDialog.Builder(act)
        .setTitle("🧠 Memory aur Teach ${assistantName()}")
        .setView(ScrollView(act).apply { addView(box) })
        .setPositiveButton("Band", null)
        .show()
}

internal fun MainActivity.showTeachDialog(editIndex: Int?) {
    val act = this
    val list = loadTaught()
    val existing = if (editIndex != null) list[editIndex] else null
    val box = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(12), dp(18), dp(8))
    }
    val qEt = EditText(act).apply { hint = "Sawal ya Command"; setText(existing?.first ?: "") }
    val aEt = EditText(act).apply { hint = "Jawab ya [CMD: CALL 0300...]"; setText(existing?.second ?: "") }
    box.addView(dlgLabel("Jab main yeh kahoon:"))
    box.addView(qEt)
    box.addView(dlgLabel("${assistantName()} yeh jawab de / kaam kare:"))
    box.addView(aEt)
    box.addView(TextView(act).apply {
        text = "Tip: [CMD: TORCH_ON], [CMD: OPEN_APP whatsapp], [CMD: CALL 0300...], [CMD: ALARM 06:30]"
        textSize = 12f
        setPadding(0, dp(6), 0, 0)
    })

    val dlg = AlertDialog.Builder(act)
        .setTitle(if (editIndex == null) "➕ Nayi Cheez Sikhayein" else "✏️ Update Karein")
        .setView(box)
        .setPositiveButton("Save") { _, _ ->
            val q = qEt.text.toString().trim()
            val a = aEt.text.toString().trim()
            if (q.isNotEmpty() && a.isNotEmpty()) {
                if (editIndex == null) list.add(q to a) else list[editIndex] = q to a
                saveTaughtList(list)
                addBubble("✅ Nayi cheez seekh li: \"$q\"", false)
            }
        }
        .setNegativeButton("Cancel", null)
    if (editIndex != null) {
        dlg.setNeutralButton("Delete") { _, _ ->
            list.removeAt(editIndex)
            saveTaughtList(list)
        }
    }
    dlg.show()
}

internal fun MainActivity.showSettings() {
    val act = this
    val box = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(12), dp(18), dp(8))
    }

    val offlineSw = Switch(act).apply {
        text = "📴 100% Offline Mode (Bina Internet / API key)"
        isChecked = offlineOnly()
    }
    box.addView(offlineSw)

    val speakSw = Switch(act).apply {
        text = "🔊 Awaaz se Jawab De"
        isChecked = prefs.getBoolean("speak", true)
    }
    box.addView(speakSw)

    box.addView(dlgLabel("Assistant ka Naam:"))
    val nameEt = EditText(act).apply { setText(assistantName()) }
    box.addView(nameEt)

    box.addView(dlgLabel("Aapka Naam:"))
    val userEt = EditText(act).apply { setText(userName()) }
    box.addView(userEt)

    box.addView(dlgLabel("AI Gender (Ladki ya Ladka):"))
    val genderRg = dlgRadioGroup(genderNames, prefs.getInt("gender", 0))
    box.addView(genderRg)

    box.addView(dlgLabel("Rishta (Relationship Mode):"))
    val relRg = dlgRadioGroup(relationNames, prefs.getInt("relation", 0))
    box.addView(relRg)

    box.addView(dlgLabel("Ehsasat (Feelings Level):"))
    val emoRg = dlgRadioGroup(emotionNames, prefs.getInt("emotion", 1))
    box.addView(emoRg)

    box.addView(Button(act).apply {
        text = "🎨 Neon Theme Color (${currentTheme().name})"
        setOnClickListener {
            val names = NovaThemes.list.map { it.name }.toTypedArray()
            AlertDialog.Builder(act)
                .setTitle("Neon Theme Chuno")
                .setItems(names) { _, which ->
                    prefs.edit().putInt("themeIdx", which).apply()
                    applyTheme()
                }
                .show()
        }
    })

    box.addView(dlgLabel("Zubaan (Language):"))
    val langRg = dlgRadioGroup(langNames, langs.indexOf(voiceLang()).coerceAtLeast(0))
    box.addView(langRg)

    var chosenPitch = pitch()
    val pitchLbl = dlgLabel("Pitch: ${String.format(Locale.US, "%.2f", chosenPitch)} (1.20=Ladki, 0.80=Ladka)")
    box.addView(pitchLbl)
    box.addView(SeekBar(act).apply {
        max = 90
        progress = ((chosenPitch - 0.6f) * 100).toInt().coerceIn(0, 90)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                chosenPitch = 0.6f + (p / 100f)
                pitchLbl.text = "Pitch: ${String.format(Locale.US, "%.2f", chosenPitch)} (1.20=Ladki, 0.80=Ladka)"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    })

    var chosenSpeed = speed()
    val speedLbl = dlgLabel("Speed: ${String.format(Locale.US, "%.2f", chosenSpeed)}")
    box.addView(speedLbl)
    box.addView(SeekBar(act).apply {
        max = 80
        progress = ((chosenSpeed - 0.6f) * 100).toInt().coerceIn(0, 80)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                chosenSpeed = 0.6f + (p / 100f)
                speedLbl.text = "Speed: ${String.format(Locale.US, "%.2f", chosenSpeed)}"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    })

    box.addView(Button(act).apply {
        text = "🎙 Phone ki Awaaz Chuno (Male / Female)"
        setOnClickListener { pickVoice() }
    })

    box.addView(Button(act).apply {
        text = "💾 Custom Voice Profile Save / Load"
        setOnClickListener { showVoiceProfiles(chosenPitch, chosenSpeed) }
    })

    box.addView(dlgLabel("Gemini API Key (Optional — Offline ke liye zaroori nahi):"))
    val keyEt = EditText(act).apply { hint = "AIza..."; setText(prefs.getString("apiKey", "") ?: "") }
    box.addView(keyEt)

    box.addView(dlgLabel("Gemini Model:"))
    val modelEt = EditText(act).apply { setText(prefs.getString("model", MainActivity.DEFAULT_MODEL) ?: MainActivity.DEFAULT_MODEL) }
    box.addView(modelEt)

    AlertDialog.Builder(act)
        .setTitle("⚙️ ${assistantName()} Full Settings")
        .setView(ScrollView(act).apply { addView(box) })
        .setPositiveButton("Save") { _, _ ->
            prefs.edit()
                .putBoolean("offlineOnly", offlineSw.isChecked)
                .putBoolean("speak", speakSw.isChecked)
                .putString("name", nameEt.text.toString().trim().ifEmpty { "NOVA" })
                .putString("userName", userEt.text.toString().trim().ifEmpty { "Dost" })
                .putInt("gender", dlgSelectedIdx(genderRg))
                .putInt("relation", dlgSelectedIdx(relRg))
                .putInt("emotion", dlgSelectedIdx(emoRg))
                .putString("voiceLang", langs[dlgSelectedIdx(langRg)])
                .putFloat("pitchVal", chosenPitch)
                .putFloat("speedVal", chosenSpeed)
                .putString("apiKey", keyEt.text.toString().trim())
                .putString("model", modelEt.text.toString().trim().ifEmpty { MainActivity.DEFAULT_MODEL })
                .apply()
            applyTheme()
            applyVoice()
            status.text = if (offlineSw.isChecked) "offline mode ready" else "settings saved ✨"
        }
        .setNegativeButton("Cancel", null)
        .show()
}

internal fun MainActivity.showVoiceProfiles(curPitch: Float, curSpeed: Float) {
    val act = this
    val arr = JSONArray(prefs.getString("voiceProfiles", "[]"))
    val names = MutableList(arr.length()) { arr.getJSONObject(it).getString("name") }
    val options = arrayOf("➕ Maujooda Awaaz ko Custom Profile Save Karein") + names.toTypedArray()

    AlertDialog.Builder(act)
        .setTitle("Custom Voice Profiles")
        .setItems(options) { _, which ->
            if (which == 0) {
                val et = EditText(act).apply { hint = "Profile ka naam (jaise: Zara Soft)" }
                AlertDialog.Builder(act)
                    .setTitle("Voice Profile Save Karein")
                    .setView(et)
                    .setPositiveButton("Save") { _, _ ->
                        val n = et.text.toString().trim()
                        if (n.isNotEmpty()) {
                            arr.put(
                                JSONObject()
                                    .put("name", n)
                                    .put("voiceName", prefs.getString("voiceName", "") ?: "")
                                    .put("pitch", curPitch.toDouble())
                                    .put("speed", curSpeed.toDouble())
                                    .put("lang", voiceLang())
                            )
                            prefs.edit().putString("voiceProfiles", arr.toString()).apply()
                            addBubble("💾 Custom Voice '$n' save ho gayi!", false)
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            } else {
                val obj = arr.getJSONObject(which - 1)
                prefs.edit()
                    .putString("voiceName", obj.optString("voiceName", ""))
                    .putFloat("pitchVal", obj.optDouble("pitch", 1.0).toFloat())
                    .putFloat("speedVal", obj.optDouble("speed", 1.0).toFloat())
                    .putString("voiceLang", obj.optString("lang", voiceLang()))
                    .apply()
                applyVoice()
                speak(sampleText())
            }
        }
        .setNegativeButton("Band", null)
        .show()
}

private fun MainActivity.dlgLabel(s: String): TextView = TextView(this).apply {
    text = s
    typeface = Typeface.DEFAULT_BOLD
    setPadding(0, dp(12), 0, dp(4))
}

private fun MainActivity.dlgRadioGroup(items: Array<String>, checked: Int): RadioGroup = RadioGroup(this).apply {
    items.forEachIndexed { idx, title ->
        addView(RadioButton(this@dlgRadioGroup).apply {
            id = View.generateViewId()
            text = title
            isChecked = idx == checked
        })
    }
}

private fun dlgSelectedIdx(rg: RadioGroup): Int {
    for (i in 0 until rg.childCount) {
        val child = rg.getChildAt(i)
        if (child is RadioButton && child.isChecked) return i
    }
    return 0
}
