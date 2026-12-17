package com.nova.assistant

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

private var monitorReceiver: BroadcastReceiver? = null
private var lastBatteryAlertAt = 0L
private var lastCallAlertAt = 0L
private var lastCallNum = ""

internal fun MainActivity.startMonitors() {
    if (monitorReceiver != null) return
    val act = this
    val rec = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    if (!ctrlOn("alert_battery")) return
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    val st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
                    val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
                    val now = System.currentTimeMillis()
                    if (!charging && pct in 1..20 && now - lastBatteryAlertAt > 15 * 60 * 1000L) {
                        lastBatteryAlertAt = now
                        act.onSystemAlert("🔋 ${honorific()} ${userName()}, aapke mobile ki battery low ho gayi hai ($pct%)! Please charge par laga lein.")
                    } else if (pct > 25) {
                        lastBatteryAlertAt = 0L
                    }
                }

                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    if (!ctrlOn("alert_calls")) return
                    val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                    if (state == TelephonyManager.EXTRA_STATE_RINGING) {
                        @Suppress("DEPRECATION")
                        val num = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: ""
                        val now = System.currentTimeMillis()
                        if (now - lastCallAlertAt < 6000L && (num.isEmpty() || num == lastCallNum)) return
                        lastCallAlertAt = now
                        lastCallNum = num
                        val who = if (num.isNotBlank()) act.lookupContactName(num) else "Kisi"
                        act.onSystemAlert("📞 ${honorific()} ${userName()}, $who ki call aa rahi hai! Bataiye ${honorific().lowercase()}, kya karun?")
                    }
                }

                Telephony.Sms.Intents.SMS_RECEIVED_ACTION -> {
                    if (!ctrlOn("alert_sms")) return
                    val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent)
                    if (msgs.isNullOrEmpty()) return
                    val senderNum = msgs[0].originatingAddress ?: "Unknown"
                    val body = msgs.joinToString(" ") { it.messageBody ?: "" }.trim()
                    val who = act.lookupContactName(senderNum)
                    act.onSystemAlert("💬 ${honorific()} ${userName()}, $who ka SMS aaya hai:\n\"${body.take(140)}\"\nBataiye ${honorific().lowercase()}, iska kya jawab bhejun?")
                }
            }
        }
    }
    monitorReceiver = rec
    val filter = IntentFilter().apply {
        addAction(Intent.ACTION_BATTERY_CHANGED)
        addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        addAction(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
    }
    ContextCompat.registerReceiver(this, rec, filter, ContextCompat.RECEIVER_EXPORTED)
}

internal fun MainActivity.stopMonitors() {
    monitorReceiver?.let {
        try { unregisterReceiver(it) } catch (_: Exception) {}
    }
    monitorReceiver = null
}

private fun Context.lookupContactName(number: String): String {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
        return number
    }
    return try {
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) ?: number else number
        } ?: number
    } catch (_: Exception) {
        number
    }
}
