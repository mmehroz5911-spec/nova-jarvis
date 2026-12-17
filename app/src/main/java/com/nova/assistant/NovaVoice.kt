package com.nova.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import java.util.Locale

internal fun MainActivity.toggleVoiceMic() {
    if (faceView.listening) {
        convoMode = false
        speechRec?.stopListening()
        faceView.listening = false
        claudeMicBtn.text = "🎙  Tap & Talk (Claude Mode)"
        status.text = "voice ruki"
    } else {
        convoMode = true
        tts?.stop()
        startInAppListening()
    }
}

internal fun MainActivity.startInAppListening() {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        return
    }
    if (!SpeechRecognizer.isRecognitionAvailable(this)) {
        addBubble("Is phone par speech engine missing hai.", false)
        return
    }
    speechRec?.destroy()
    speechRec = SpeechRecognizer.createSpeechRecognizer(this).apply {
        setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                faceView.listening = true
                status.text = "sun rahi hoon..."
                claudeMicBtn.text = "🔴 Sun rahi hoon... (Tap to Stop)"
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                faceView.voiceLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                faceView.listening = false
                faceView.voiceLevel = 0f
                claudeMicBtn.text = "🎙  Tap & Talk (Claude Mode)"
            }
            override fun onError(error: Int) {
                faceView.listening = false
                faceView.voiceLevel = 0f
                claudeMicBtn.text = "🎙  Tap & Talk (Claude Mode)"
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    status.text = "dubara mic dabayein"
                }
            }
            override fun onPartialResults(partial: Bundle?) {
                val p = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!p.isNullOrBlank()) faceCaption.text = p
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                faceView.listening = false
                faceView.voiceLevel = 0f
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

internal fun MainActivity.applyVoice() {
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

internal fun MainActivity.previewUploadedVoice() {
    val u = prefs.getString("uploadedVoiceUri", "") ?: ""
    if (u.isEmpty()) return
    try {
        previewPlayer?.release()
        previewPlayer = MediaPlayer().apply {
            setDataSource(this@previewUploadedVoice, Uri.parse(u))
            setOnCompletionListener { faceView.speaking = false }
            prepare()
            faceView.speaking = true
            start()
        }
    } catch (_: Exception) {
        addBubble("Audio play nahi ho saki.", false)
    }
}

internal fun MainActivity.speak(text: String) {
    val clean = text.replace(Regex("[\\p{So}*_#`]"), " ").replace(Regex("\\s+"), " ").trim()
    if (clean.isEmpty()) return
    val elKey = prefs.getString("elKey", "") ?: ""
    val elId = prefs.getString("elVoiceId", "") ?: ""
    if (elKey.isNotBlank() && elId.isNotBlank() && isOnline()) {
        orb.busy = true
        faceView.speaking = true
        playElevenLabsVoice(clean, elKey, elId,
            onDone = {
                orb.busy = false
                faceView.speaking = false
                if (convoMode && !busy) startInAppListening()
            },
            onFallback = { speakWithTts(clean) }
        )
    } else {
        speakWithTts(clean)
    }
}

private fun MainActivity.speakWithTts(clean: String) {
    val t = tts ?: return
    if (!ttsReady) return
    orb.busy = true
    faceView.speaking = true
    t.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "nova")
}

internal fun MainActivity.sampleText(): String = when (voiceLang()) {
    "ur-PK" -> "السلام علیکم سر، میں ${assistantName()} ہوں۔"
    "hi-IN" -> "नमस्ते सर, मैं ${assistantName()} हूँ।"
    "pa-IN" -> "ਸਤ ਸ੍ਰੀ ਅਕਾਲ, ਮੈਂ ${assistantName()} ਹਾਂ।"
    else -> "Hello ${honorific()} ${userName()}, I am ${assistantName()}."
}
