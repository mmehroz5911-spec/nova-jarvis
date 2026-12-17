package com.nova.assistant

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal fun MainActivity.send() {
    val msg = input.text.toString().trim()
    if (msg.isEmpty()) return
    input.setText("")
    sendText(msg)
}

internal fun MainActivity.sendText(msg: String) {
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

internal fun MainActivity.isOnline(): Boolean {
    return try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        cm.getNetworkCapabilities(net)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) { false }
}

private fun MainActivity.systemPrompt(): String {
    val gPrompt = if (isFemale()) {
        "Tum ek ladki (female) AI dost ho. Female Urdu grammar use karo ('main kar rahi hoon')."
    } else {
        "Tum ek ladke (male) AI dost ho. Male Urdu grammar use karo ('main kar raha hoon')."
    }
    val uAddr = "User ka naam ${userName()} hai aur unhein '${honorific()}' aur ${if (userIsMale()) "male grammar ('aap kaise hain')" else "female grammar"} se mukhatib karo."
    val mem = loadMemory().let { if (it.isEmpty()) "Kuch nahi." else it.joinToString("\n") { m -> "- $m" } }
    val taught = loadTaught().let { if (it.isEmpty()) "" else "\nSikhayi baatein:\n" + it.joinToString("\n") { t -> "- ${t.first} -> ${t.second}" } }
    val script = when (voiceLang()) { "ur-PK" -> "Urdu (Nastaliq)"; "hi-IN" -> "Hindi"; "pa-IN" -> "Punjabi"; else -> "" }
    val voiceLine = if (speakOn() && script.isNotEmpty()) "Alag line par [BOL: ...] mein wahi jawab $script likhai mein do." else ""

    return """
Tum "${assistantName()}" ho. Tumhe Sir Mehroz ne banaya hai (Creator: Mehroz). $uAddr
$gPrompt
ZAROORI: Tumhare paas REAL VOICE FEATURE MAUJOOD HAI (Android Text-to-Speech aur live voice screen). Kabhi yeh mat kaho ke tum voice mein baat nahi kar saktin!
Roman Urdu/English mein 1-4 chhote jumlon mein natural jawab do. Sahi/galat ka acha mashwara do.
Yaad baatein:
$mem$taught
Commands: [CMD: TORCH_ON], [CMD: TORCH_OFF], [CMD: OPEN_APP name], [CMD: CALL number], [CMD: SMS num|msg], [CMD: WHATSAPP num|msg], [CMD: VOLUME_UP], [CMD: VOLUME_DOWN], [CMD: VOLUME_MAX], [CMD: VOLUME_MUTE], [CMD: ALARM HH:MM], [CMD: TIMER sec], [CMD: WIFI], [CMD: BLUETOOTH], [CMD: BRIGHTNESS], [CMD: SETTINGS], [CMD: BACK], [CMD: HOME], [CMD: NOTIFICATIONS], [CMD: SCREENSHOT], [CMD: LOCK].
Agar ahem baat ho to [YAAD: baat] likho. $voiceLine
Aakhir mein likho: [MOOD: khush] ya [MOOD: udaas] ya [MOOD: pareshan] ya [MOOD: shaant] ya [MOOD: josh]
""".trimIndent()
}

private fun MainActivity.callGemini(key: String): String {
    val model = prefs.getString("model", MainActivity.DEFAULT_MODEL) ?: MainActivity.DEFAULT_MODEL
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
    if (code !in 200..299) return "ERR:HTTP $code ${text.take(200)}"
    val parts = JSONObject(text).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
    val sb = StringBuilder()
    for (i in 0 until parts.length()) {
        val p = parts.getJSONObject(i)
        if (!p.optBoolean("thought", false) && p.has("text")) sb.append(p.getString("text"))
    }
    return sb.toString().trim()
}

private fun MainActivity.handleReply(bubble: TextView, originalMsg: String, result: String) {
    busy = false
    orb.busy = false
    if (result.startsWith("ERR:")) {
        if (history.length() > 0) history.remove(history.length() - 1)
        val off = runOfflineBrain(originalMsg)
        bubble.text = off.first
        faceCaption.text = off.first
        status.text = "offline fallback"
        if (speakOn()) speak(off.second ?: off.first)
        return
    }
    val bolRe = Regex("\\[BOL:\\s*(.+?)\\]", RegexOption.DOT_MATCHES_ALL)
    val yaadRe = Regex("\\[YAAD:\\s*(.+?)\\]")
    val moodRe = Regex("\\[MOOD:\\s*(.+?)\\]")
    val cmdRe = Regex("\\[CMD:\\s*(.+?)\\]")

    val speech = bolRe.find(result)?.groupValues?.get(1)?.trim()
    if (prefs.getBoolean("autoMem", true)) yaadRe.findAll(result).forEach { saveMemory(it.groupValues[1].trim()) }
    val mood = moodRe.find(result)?.groupValues?.get(1)?.trim()?.lowercase() ?: "shaant"
    faceView.mood = mood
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
    faceCaption.text = clean
    status.text = when (mood) {
        "khush" -> "khush 😊"; "udaas" -> "udaas 😔"; "pareshan" -> "pareshan 😟"; "josh" -> "josh mein 🔥"; else -> "shaant ✨"
    }
    if (speakOn()) speak(speech ?: clean)
}
