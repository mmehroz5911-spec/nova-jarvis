package com.nova.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun MainActivity.ctrlOn(key: String): Boolean = prefs.getBoolean(key, true)

internal fun MainActivity.loadMemory(): MutableList<String> {
    val arr = JSONArray(prefs.getString("memories", "[]"))
    return MutableList(arr.length()) { arr.getString(it) }
}

internal fun MainActivity.saveMemory(item: String) {
    val list = loadMemory()
    if (list.any { it.equals(item, ignoreCase = true) }) return
    list.add(item)
    prefs.edit().putString("memories", JSONArray(list).toString()).apply()
}

internal fun MainActivity.loadTaught(): MutableList<Pair<String, String>> {
    val arr = JSONArray(prefs.getString("taught", "[]"))
    val out = mutableListOf<Pair<String, String>>()
    for (i in 0 until arr.length()) {
        val o = arr.getJSONObject(i)
        out.add(o.getString("q") to o.getString("a"))
    }
    return out
}

internal fun MainActivity.saveTaughtList(list: List<Pair<String, String>>) {
    val arr = JSONArray()
    for ((q, a) in list) arr.put(JSONObject().put("q", q).put("a", a))
    prefs.edit().putString("taught", arr.toString()).apply()
}

internal fun MainActivity.matchTaughtRule(msg: String): String? {
    val low = msg.lowercase().trim()
    for ((q, a) in loadTaught()) {
        val ql = q.lowercase().trim()
        if (ql.isNotEmpty() && (low == ql || low.contains(ql))) return a
    }
    return null
}

internal fun MainActivity.extractAndRunCommands(text: String): String {
    val cmdRe = Regex("\\[CMD:\\s*(.+?)\\]")
    val logs = mutableListOf<String>()
    cmdRe.findAll(text).forEach {
        val res = executeCommand(it.groupValues[1].trim())
        if (!res.isNullOrBlank()) logs.add(res)
    }
    val clean = text.replace(cmdRe, "").trim()
    return listOf(clean, logs.joinToString("\n")).filter { it.isNotBlank() }.joinToString("\n")
}

internal fun MainActivity.runOfflineBrain(msg: String): Pair<String, String?> {
    val custom = matchTaughtRule(msg)
    if (custom != null) {
        val out = extractAndRunCommands(custom)
        return out to out
    }
    val m = msg.lowercase().trim()

    if (m.contains("torch") || m.contains("flash") || m.contains("light") || m.contains("batti")) {
        val off = m.contains("off") || m.contains("band") || m.contains("bujha")
        return (executeCommand(if (off) "TORCH_OFF" else "TORCH_ON") ?: "Done!").let { it to it }
    }
    if (m.contains("screenshot")) return (executeCommand("SCREENSHOT") ?: "Done!").let { it to it }
    if (m.contains("lock screen") || m.contains("screen lock") || m.contains("phone lock")) return (executeCommand("LOCK") ?: "Done!").let { it to it }
    if (m == "back" || m.contains("back jao") || m.contains("peeche jao")) return (executeCommand("BACK") ?: "Done!").let { it to it }
    if (m.contains("home screen") || m == "home") return (executeCommand("HOME") ?: "Done!").let { it to it }
    if (m.contains("notification")) return (executeCommand("NOTIFICATIONS") ?: "Done!").let { it to it }

    if (m.contains("volume") || m.contains("awaaz") || m.contains("awaz") || m.contains("mute") || m.contains("silent")) {
        val cmd = when {
            m.contains("mute") || m.contains("band") || m.contains("silent") || m.contains("chup") -> "VOLUME_MUTE"
            m.contains("full") || m.contains("max") -> "VOLUME_MAX"
            m.contains("down") || m.contains("kam") || m.contains("ahista") -> "VOLUME_DOWN"
            else -> "VOLUME_UP"
        }
        return (executeCommand(cmd) ?: "Done!").let { it to it }
    }
    if (m.contains("wifi")) return (executeCommand("WIFI") ?: "") to null
    if (m.contains("bluetooth")) return (executeCommand("BLUETOOTH") ?: "") to null
    if (m.contains("brightness") || m.contains("roshni")) return (executeCommand("BRIGHTNESS") ?: "") to null
    if (m.contains("phone settings") || m == "settings") return (executeCommand("SETTINGS") ?: "") to null

    if (m.contains("alarm")) {
        val nums = Regex("\\d+").findAll(m).map { it.value.toInt() }.toList()
        val hr = (nums.getOrNull(0) ?: 7).coerceIn(0, 23)
        val mn = (nums.getOrNull(1) ?: 0).coerceIn(0, 59)
        return (executeCommand("ALARM $hr:$mn") ?: "Alarm!").let { it to it }
    }
    if (m.contains("timer")) {
        val sec = Regex("\\d+").find(m)?.value?.toIntOrNull() ?: 60
        return (executeCommand("TIMER $sec") ?: "Timer!").let { it to it }
    }
    if (m.startsWith("call ") || m.contains("phone milao") || m.contains("call karo")) {
        val num = Regex("[+0-9]{5,}").find(m)?.value
        if (num != null) return (executeCommand("CALL $num") ?: "Calling...").let { it to it }
    }
    for (k in listOf("open ", "kholo ", "chalao ", "launch ")) {
        if (m.contains(k)) {
            val target = m.substringAfter(k).replace("app", "").trim()
            if (target.isNotEmpty()) return (executeCommand("OPEN_APP $target") ?: "Opening...").let { it to it }
        }
    }
    if (m.endsWith("kholo") || m.endsWith("chalao") || m.endsWith("open")) {
        val target = m.replace("kholo", "").replace("chalao", "").replace("open", "").trim()
        if (target.isNotEmpty()) return (executeCommand("OPEN_APP $target") ?: "Opening...").let { it to it }
    }
    if (m.contains("time") || m.contains("waqt") || m.contains("baje")) {
        val t = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        return "${honorific()} ${userName()}, abhi $t ho rahe hain." to null
    }
    if (m.contains("date") || m.contains("tareekh") || m.contains("din")) {
        val d = SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault()).format(Date())
        return "${honorific()}, aaj $d hai." to null
    }
    if (m.contains("battery") || m.contains("charge")) {
        return "${honorific()} ${userName()}, phone ki battery abhi ${getBatteryPct()}% hai." to null
    }
    val mathMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*([+\\-*/x])\\s*(\\d+(?:\\.\\d+)?)").find(m)
    if (mathMatch != null) {
        val a = mathMatch.groupValues[1].toDouble()
        val op = mathMatch.groupValues[2]
        val b = mathMatch.groupValues[3].toDouble()
        val ans = when (op) {
            "+" -> a + b; "-" -> a - b; "*", "x" -> a * b
            "/" -> if (b != 0.0) a / b else Double.NaN
            else -> Double.NaN
        }
        val cleanAns = if (ans % 1.0 == 0.0) ans.toLong().toString() else String.format(Locale.US, "%.2f", ans)
        return "${honorific()}, jawab hai: $cleanAns" to null
    }

    val fem = isFemale()
    val h = honorific()
    val reply = when {
        m.contains("banaya") || m.contains("creator") || m.contains("malik") || m.contains("owner") || m.contains("who made") ->
            if (fem) "Mujhe Sir Mehroz ne banaya hai! Main unhi ki banayi hui personal AI assistant hoon." else "Mujhe Sir Mehroz ne banaya hai! Main unhi ka banaya hua AI assistant hoon."
        m.contains("salam") || m.contains("hello") || m.contains("hi") || m.contains("assalam") ->
            if (fem) "Wa-Alaikum-Assalam $h ${userName()}! Main yahin hoon aapke liye." else "Wa-Alaikum-Assalam $h ${userName()}! Kya haal hain?"
        m.contains("kaise ho") || m.contains("kya haal") || m.contains("kaisi ho") || m.contains("theek") ->
            if (fem) "Main bilkul theek hoon $h ${userName()}! Aap sunayein, kaise hain?" else "Main ekdam fit hoon $h ${userName()}! Aap sunayein?"
        m.contains("udaas") || m.contains("akela") || m.contains("yaad") || m.contains("tension") ->
            if (fem) "$h ${userName()}, udaas mat hon... main hoon na aapke saath. Dil halka kar lein, sab theek ho jayega." else "Tension na lein $h ${userName()}, main saath khada hoon!"
        m.contains("mashwara") || m.contains("galat") || m.contains("sahi") || m.contains("advice") ->
            "$h ${userName()}, sahi aur galat ka farq dil aur aql dono se dekhein. Hamesha sach aur sahi rasta chunein."
        m.contains("naam") || m.contains("kon ho") || m.contains("kaun ho") ->
            "Main ${assistantName()} hoon — Sir Mehroz ki personal AI assistant!"
        else ->
            "Abhi Offline Mode chal raha hai $h ${userName()}. Aap mobile commands (torch, apps, call, alarm, settings), time/battery ya 🧠 mein sikhayi baatein pooch sakte hain!"
    }
    return reply to reply
}

private fun Context.getBatteryPct(): Int {
    val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    return if (level >= 0 && scale > 0) (level * 100) / scale else 0
}

internal fun MainActivity.executeCommand(raw: String): String? {
    val parts = raw.trim().split(" ", limit = 2)
    val cmd = parts[0].uppercase()
    val arg = parts.getOrNull(1)?.trim() ?: ""

    return when (cmd) {
        "TORCH_ON", "TORCH_OFF" -> if (!ctrlOn("ctrl_torch")) "🚫 Flashlight control band hai." else setTorch(cmd == "TORCH_ON")
        "OPEN_APP" -> if (!ctrlOn("ctrl_apps")) "🚫 Apps control band hai." else openAppByName(arg)
        "CALL" -> if (!ctrlOn("ctrl_calls")) "🚫 Calls control band hai." else makeCall(arg)
        "SMS" -> {
            if (!ctrlOn("ctrl_sms")) return "🚫 SMS control band hai."
            val p = arg.split("|", limit = 2)
            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${p.getOrNull(0)?.trim() ?: ""}")).apply {
                putExtra("sms_body", p.getOrNull(1)?.trim() ?: "")
            })
            "📩 SMS screen khol di."
        }
        "WHATSAPP" -> {
            if (!ctrlOn("ctrl_sms")) return "🚫 WhatsApp control band hai."
            val p = arg.split("|", limit = 2)
            val num = p.getOrNull(0)?.replace(Regex("[^0-9]"), "") ?: ""
            val msg = p.getOrNull(1)?.trim() ?: ""
            val url = if (num.isNotEmpty()) "https://wa.me/$num?text=${URLEncoder.encode(msg, "UTF-8")}" else "https://api.whatsapp.com/send?text=${URLEncoder.encode(msg, "UTF-8")}"
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            "💬 WhatsApp khol diya."
        }
        "VOLUME_UP", "VOLUME_DOWN", "VOLUME_MAX", "VOLUME_MUTE" -> if (!ctrlOn("ctrl_volume")) "🚫 Volume control band hai." else adjustVolume(cmd)
        "ALARM" -> {
            if (!ctrlOn("ctrl_alarm")) return "🚫 Alarm control band hai."
            val hm = arg.split(":")
            val hr = (hm.getOrNull(0)?.toIntOrNull() ?: 7).coerceIn(0, 23)
            val mn = (hm.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
            try {
                startActivity(Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, hr); putExtra(AlarmClock.EXTRA_MINUTES, mn); putExtra(AlarmClock.EXTRA_MESSAGE, assistantName())
                })
                "⏰ $hr:${mn.toString().padStart(2, '0')} ka alarm set kar diya."
            } catch (_: Exception) { "Alarm app nahi mila." }
        }
        "TIMER" -> {
            if (!ctrlOn("ctrl_alarm")) return "🚫 Timer control band hai."
            val sec = arg.toIntOrNull() ?: 60
            try {
                startActivity(Intent(AlarmClock.ACTION_SET_TIMER).apply { putExtra(AlarmClock.EXTRA_LENGTH, sec) })
                "⏳ $sec seconds ka timer laga diya."
            } catch (_: Exception) { "Timer app nahi mila." }
        }
        "WIFI", "BLUETOOTH", "BRIGHTNESS", "SETTINGS" -> {
            if (!ctrlOn("ctrl_settings")) return "🚫 Settings control band hai."
            val action = when (cmd) {
                "WIFI" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
                "BLUETOOTH" -> Settings.ACTION_BLUETOOTH_SETTINGS
                "BRIGHTNESS" -> Settings.ACTION_DISPLAY_SETTINGS
                else -> Settings.ACTION_SETTINGS
            }
            startActivity(Intent(action))
            "⚙️ $cmd settings khol di."
        }
        "BACK", "HOME", "RECENTS", "NOTIFICATIONS", "QUICK", "LOCK", "SCREENSHOT" -> {
            if (!ctrlOn("ctrl_screen")) return "🚫 Screen control band hai."
            val svc = NovaAccessibilityService.instance ?: return "⚠️ Screen control ke liye 📱 mein 'Accessibility Service' ON karein."
            if (svc.runAction(cmd)) "✅ $cmd kar diya." else "⚠️ Is phone par yeh action support nahi hai."
        }
        else -> null
    }
}

private fun Context.setTorch(on: Boolean): String {
    return try {
        val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        for (id in cm.cameraIdList) {
            if (cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
                cm.setTorchMode(id, on)
                return if (on) "🔦 Flashlight ON kar di." else "🔦 Flashlight OFF kar di."
            }
        }
        "Flashlight nahi mili."
    } catch (e: Exception) { "Flashlight error: ${e.message}" }
}

private fun Context.openAppByName(query: String): String {
    val q = query.lowercase().trim()
    if (q.isEmpty()) return "App ka naam batayein."
    val pm = packageManager
    val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) || it.activityInfo.packageName.lowercase().contains(q) }
    return if (match != null) {
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
            "🚀 ${match.loadLabel(pm)} khol diya."
        } else "App open nahi ho saka."
    } else "'$query' naam ka app nahi mila."
}

private fun Context.makeCall(number: String): String {
    val clean = number.replace(Regex("[^+0-9]"), "")
    if (clean.isEmpty()) return "Phone number sahi nahi hai."
    val canDirect = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
    startActivity(Intent(if (canDirect) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:$clean")))
    return if (canDirect) "📞 $clean par call mila rahi hoon..." else "📞 Dialer khol diya ($clean)."
}

private fun Context.adjustVolume(cmd: String): String {
    val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    when (cmd) {
        "VOLUME_UP" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
        "VOLUME_DOWN" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        "VOLUME_MAX" -> am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), AudioManager.FLAG_SHOW_UI)
        "VOLUME_MUTE" -> am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
    }
    return "🔊 Volume update kar diya."
}

internal fun MainActivity.playElevenLabsVoice(text: String, apiKey: String, voiceId: String, onDone: () -> Unit, onFallback: () -> Unit) {
    Thread {
        try {
            val conn = URL("https://api.elevenlabs.io/v1/text-to-speech/$voiceId").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 12000
            conn.readTimeout = 25000
            conn.setRequestProperty("xi-api-key", apiKey)
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "audio/mpeg")
            conn.doOutput = true
            val body = JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) {
                runOnUiThread { onFallback() }
                return@Thread
            }
            val file = File(cacheDir, "nova_voice.mp3")
            conn.inputStream.use { inp -> file.outputStream().use { out -> inp.copyTo(out) } }
            runOnUiThread {
                try {
                    val mp = MediaPlayer()
                    mp.setDataSource(file.absolutePath)
                    mp.setOnCompletionListener { it.release(); onDone() }
                    mp.setOnErrorListener { p, _, _ -> p.release(); onFallback(); true }
                    mp.prepare()
                    mp.start()
                } catch (_: Exception) { onFallback() }
            }
        } catch (_: Exception) {
            runOnUiThread { onFallback() }
        }
    }.start()
}
