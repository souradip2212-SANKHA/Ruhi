
package com.ruhi.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import com.k2fsa.sherpa.onnx.*
import com.ruhi.assistant.brain.OfflineAssistantBrain
import com.ruhi.assistant.brain.SpeechLanguage
import java.util.Locale

class MainActivity : Activity() {

    private val sampleRate = 16000
    private val requestCode = 1001

    private lateinit var screen: TextView
    private lateinit var languageButton: Button

    private val speechLanguages = listOf(
        SpeechLanguage("Auto", null),
        SpeechLanguage("বাংলা", "bn-IN"),
        SpeechLanguage("English", "en-IN"),
        SpeechLanguage("Hindi / Hinglish", "hi-IN")
    )
    private var selectedSpeechLanguageIndex = 0
    private val brain = OfflineAssistantBrain()

    private var tts: TextToSpeech? = null
    private var ttsInitializationComplete = false
    private var ttsReady = false
    private var pendingSpeech: Pair<String, Locale>? = null
    private var recognizer: SpeechRecognizer? = null

    private var spotter: KeywordSpotter? = null
    private var stream: OnlineStream? = null

    private var modelReady = false
    private var permissionGranted = false

    @Volatile
    private var listening = false

    @Volatile
    private var recognitionActive = false

    private var audioRecord: AudioRecord? = null
    private var recordingThread: Thread? = null

    private val handler = Handler(Looper.getMainLooper())

    private val modelDir =
        "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        selectedSpeechLanguageIndex = getSharedPreferences("rumi_settings", MODE_PRIVATE)
            .getInt("speech_language_index", 0)
            .coerceIn(0, speechLanguages.lastIndex)

        screen = TextView(this).apply {
            text = "Rumi\nStarting..."
            textSize = 24f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
            setPadding(24, 24, 24, 24)
        }

        languageButton = Button(this).apply {
            setOnClickListener {
                selectedSpeechLanguageIndex =
                    (selectedSpeechLanguageIndex + 1) % speechLanguages.size
                getSharedPreferences("rumi_settings", MODE_PRIVATE)
                    .edit()
                    .putInt("speech_language_index", selectedSpeechLanguageIndex)
                    .apply()
                updateLanguageButton()
                screen.text = "Rumi\nLanguage set to ${speechLanguages[selectedSpeechLanguageIndex].label}."
            }
        }
        updateLanguageButton()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(languageButton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(screen, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ))
        }
        setContentView(content)

        tts = TextToSpeech(this) { status ->
            handler.post {
                ttsInitializationComplete = true
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    tts?.setOnUtteranceProgressListener(
                        object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) = Unit

                            override fun onDone(utteranceId: String?) {
                                resumeWakeWordAfterSpeech()
                            }

                            @Suppress("OVERRIDE_DEPRECATION")
                            override fun onError(utteranceId: String?) {
                                resumeWakeWordAfterSpeech()
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                resumeWakeWordAfterSpeech()
                            }
                        }
                    )
                    pendingSpeech?.let { (text, locale) ->
                        pendingSpeech = null
                        speakWithOfflineVoice(text, locale)
                    }
                } else {
                    pendingSpeech?.let { (text, locale) ->
                        pendingSpeech = null
                        showVoiceUnavailable(locale)
                    }
                }
            }
        }

        permissionGranted =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        if (!permissionGranted) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                requestCode
            )
        }

        setupSpeechRecognizer()

        screen.text = "Rumi\nLoading wake-word model..."

        Thread {
            try {
                val config = KeywordSpotterConfig(
                    featConfig = FeatureConfig(
                        sampleRate = sampleRate,
                        featureDim = 80
                    ),
                    modelConfig = OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(
                            encoder = "$modelDir/encoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                            decoder = "$modelDir/decoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                            joiner = "$modelDir/joiner-epoch-12-avg-2-chunk-16-left-64.onnx"
                        ),
                        tokens = "$modelDir/tokens.txt",
                        modelType = "zipformer2",
                        numThreads = 2
                    ),
                    keywordsFile = "$modelDir/keywords.txt"
                )

                val newSpotter = KeywordSpotter(
                    assetManager = assets,
                    config = config
                )

                val newStream = newSpotter.createStream()

                runOnUiThread {
                    spotter = newSpotter
                    stream = newStream
                    modelReady = true

                    screen.text = "Rumi\nReady. Say Rumi!"

                    startIfReady()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    screen.text = "Model error:\n${e.message}"
                }
            }
        }.start()
    }

    private fun setupSpeechRecognizer() {

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            screen.text =
                "Speech Recognition is not available on this phone."
            return
        }

        recognizer = SpeechRecognizer.createSpeechRecognizer(this)

        recognizer?.setRecognitionListener(
            object : RecognitionListener {

                override fun onReadyForSpeech(params: Bundle?) {
                    screen.text = "Rumi\nListening to your voice..."
                }

                override fun onBeginningOfSpeech() {
                    screen.text = "Rumi\nHearing you..."
                }

                override fun onRmsChanged(rmsdB: Float) {}

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    screen.text = "Rumi\nUnderstanding..."
                }

                override fun onError(error: Int) {
                    recognitionActive = false

                    screen.text = "Rumi\n${recognitionErrorMessage(error)}"

                    handler.postDelayed({
                        startIfReady()
                    }, 1000)
                }

                override fun onResults(results: Bundle?) {

                    recognitionActive = false

                    val matches = results?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    )

                    val spokenText = matches?.firstOrNull()

                    if (!spokenText.isNullOrBlank()) {
                        val interpretation = brain.understand(spokenText)
                        screen.text = "Rumi heard:\n\n$spokenText\n\n${interpretation.summary}"
                        speakAssistantResponse(interpretation.summary)
                    } else {
                        screen.text = "Rumi\nCould not understand."
                        handler.postDelayed({ startIfReady() }, 1000)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    )

                    val partialText = matches?.firstOrNull()

                    if (!partialText.isNullOrBlank()) {
                        screen.text =
                            "Rumi hearing:\n\n$partialText"
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            }
        )
    }

    private fun startSpeechRecognition() {

        if (recognizer == null) {
            screen.text = "Speech Recognition unavailable."
            recognitionActive = false
            startIfReady()
            return
        }

        try {
            val intent = Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            )

            intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )

            val selectedLanguage = speechLanguages[selectedSpeechLanguageIndex]
            if (selectedLanguage.tag != null) {
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLanguage.tag)
            } else if (Build.VERSION.SDK_INT < 34) {
                intent.putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE,
                    defaultSpeechLanguage()
                )
            }

            intent.putExtra(
                RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                true
            )

            intent.putExtra(
                RecognizerIntent.EXTRA_MAX_RESULTS,
                3
            )

            if (Build.VERSION.SDK_INT >= 34 && selectedLanguage.tag == null) {
                intent.putExtra(
                    RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                    RecognizerIntent.LANGUAGE_SWITCH_BALANCED
                )
                intent.putStringArrayListExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                    arrayListOf("bn-IN", "en-IN", "hi-IN")
                )
                intent.putStringArrayListExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES,
                    arrayListOf("bn-IN", "en-IN", "hi-IN")
                )
            }

            screen.text = "Rumi\nListening to you..."

            recognizer?.startListening(intent)

        } catch (e: Exception) {
            recognitionActive = false
            screen.text =
                "Speech error:\n${e.message}"

            startIfReady()
        }
    }

    private fun updateLanguageButton() {
        val selected = speechLanguages[selectedSpeechLanguageIndex]
        languageButton.text = "Speech language: ${selected.label}  ·  Tap to change"
    }

    private fun speakAssistantResponse(text: String) {
        val locale = responseLocale(text)
        if (!ttsInitializationComplete) {
            pendingSpeech = text to locale
            handler.postDelayed({
                if (pendingSpeech?.first == text) {
                    pendingSpeech = null
                    showVoiceUnavailable(locale)
                }
            }, 5000)
            return
        }
        if (!ttsReady) {
            showVoiceUnavailable(locale)
            return
        }
        speakWithOfflineVoice(text, locale)
    }

    private fun speakWithOfflineVoice(text: String, locale: Locale) {
        val engine = tts ?: run {
            showVoiceUnavailable(locale)
            return
        }
        val localVoice = engine.voices
            ?.asSequence()
            ?.filterNot { it.isNetworkConnectionRequired }
            ?.filter { it.locale.language == locale.language }
            ?.sortedByDescending { it.locale.country == locale.country }
            ?.firstOrNull()

        if (localVoice == null) {
            showVoiceUnavailable(locale)
            return
        }

        engine.voice = localVoice
        val result = engine.speak(
            text,
            TextToSpeech.QUEUE_FLUSH,
            Bundle(),
            "rumi-${System.currentTimeMillis()}"
        )
        if (result == TextToSpeech.ERROR) showVoiceUnavailable(locale)
    }

    private fun responseLocale(text: String): Locale = when {
        text.any { it in '\u0980'..'\u09FF' } -> Locale.forLanguageTag("bn-IN")
        text.any { it in '\u0900'..'\u097F' } -> Locale.forLanguageTag("hi-IN")
        else -> Locale.forLanguageTag("en-IN")
    }

    private fun showVoiceUnavailable(locale: Locale) {
        val languageName = when (locale.language) {
            "bn" -> "Bengali"
            "hi" -> "Hindi"
            else -> "English"
        }
        screen.append("\n\nOffline $languageName voice is unavailable. Add it in Android Text-to-Speech settings.")
        handler.postDelayed({ startIfReady() }, 1000)
    }

    private fun resumeWakeWordAfterSpeech() {
        handler.post {
            if (!isFinishing && !isDestroyed) {
                handler.postDelayed({ startIfReady() }, 300)
            }
        }
    }

    private fun recognitionErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Retrying…"
        SpeechRecognizer.ERROR_CLIENT -> "Recognition was interrupted. Retrying…"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK -> "Speech service network error. Retrying…"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech service timed out. Retrying…"
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech match. Say Rumi to try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service is busy. Retrying…"
        SpeechRecognizer.ERROR_SERVER -> "Speech service error. Retrying…"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I did not hear speech. Say Rumi to try again."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "This language is not supported by the phone's speech service."
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Download this language in the phone's speech settings."
        else -> "Speech recognition error ($error). Retrying…"
    }

    private fun defaultSpeechLanguage(): String {
        val deviceLanguage = Locale.getDefault().language
        return when (deviceLanguage) {
            "bn" -> "bn-IN"
            "hi" -> "hi-IN"
            "en" -> "en-IN"
            else -> "en-IN"
        }
    }

    private fun startIfReady() {
        if (
            modelReady &&
            permissionGranted &&
            !listening &&
            !recognitionActive
        ) {
            startListening()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == this.requestCode) {

            permissionGranted =
                grantResults.isNotEmpty() &&
                    grantResults[0] ==
                    PackageManager.PERMISSION_GRANTED

            if (permissionGranted) {
                startIfReady()
            } else {
                screen.text =
                    "Microphone permission is needed."
            }
        }
    }

    private fun stopWakeWordListening() {

        listening = false

        val recorder = audioRecord

        try {
            if (recorder?.recordingState ==
                AudioRecord.RECORDSTATE_RECORDING
            ) {
                recorder.stop()
            }
        } catch (_: Exception) {
        }

        try {
            recordingThread?.join(1000)
        } catch (_: InterruptedException) {
        }

        try {
            recorder?.release()
        } catch (_: Exception) {
        }

        audioRecord = null
        recordingThread = null
    }

    private fun startListening() {

        if (listening || recognitionActive) return

        try {

            val minBuffer = AudioRecord.getMinBufferSize(
                sampleRate,
       
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )

            if (minBuffer <= 0) {
                screen.text = "Microphone error"
                return
            }

            val bufferBytes = maxOf(minBuffer * 2, 8192)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes
            )

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                screen.text = "Microphone unavailable"
                return
            }

            audioRecord = recorder

            recorder.startRecording()

            listening = true

            screen.text = "Rumi\nListening for Rumi..."

            recordingThread = Thread {

                val buffer = ShortArray(bufferBytes / 2)

                while (listening && !recognitionActive) {

                    val count = recorder.read(
                        buffer,
                        0,
                        buffer.size
                    )

                    if (count > 0) {

                        val samples = FloatArray(count) {
                            buffer[it] / 32768.0f
                        }

                        val currentStream = stream ?: break
                        val currentSpotter = spotter ?: break

                        currentStream.acceptWaveform(
                            samples,
                            sampleRate
                        )

                        while (currentSpotter.isReady(currentStream)) {

                            currentSpotter.decode(currentStream)

                            val keyword =
                                currentSpotter.getResult(
                                    currentStream
                                ).keyword

                            if (keyword.isNotBlank()) {

                                currentSpotter.reset(currentStream)

                                recognitionActive = true

                                runOnUiThread {

                                    stopWakeWordListening()

                                    startSpeechRecognition()
                                }

                                break
                            }
                        }

                    } else if (count < 0) {
                        break
                    }
                }
            }

            recordingThread?.start()

        } catch (e: Exception) {

            listening = false

            screen.text =
                "Audio error:\n${e.message}"
        }
    }

    override fun onDestroy() {

        listening = false
        recognitionActive = false

        handler.removeCallbacksAndMessages(null)

        stopWakeWordListening()

        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }

        recognizer = null

        try {
            stream?.release()
            spotter?.release()
        } catch (_: Exception) {
        }

        tts?.shutdown()

        super.onDestroy()
    }
}
