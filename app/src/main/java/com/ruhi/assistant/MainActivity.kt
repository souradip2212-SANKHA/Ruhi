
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
import android.view.Gravity
import android.widget.TextView
import android.graphics.Color
import com.k2fsa.sherpa.onnx.*
import java.util.Locale

class MainActivity : Activity() {

    private val sampleRate = 16000
    private val requestCode = 1001

    private lateinit var screen: TextView

    private var tts: TextToSpeech? = null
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

        screen = TextView(this).apply {
            text = "RUHI\nRumi is starting..."
            textSize = 24f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
            setPadding(24, 24, 24, 24)
        }

        setContentView(screen)

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("bn", "IN")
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

        screen.text = "RUHI\nLoading Rumi..."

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

                    screen.text = "RUHI\nReady. Say Rumi!"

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
                    screen.text = "RUHI\nListening to your voice..."
                }

                override fun onBeginningOfSpeech() {
                    screen.text = "RUHI\nHearing you..."
                }

                override fun onRmsChanged(rmsdB: Float) {}

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    screen.text = "RUHI\nUnderstanding..."
                }

                override fun onError(error: Int) {
                    recognitionActive = false

                    screen.text =
                        "RUHI\nRecognition error: $error"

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
                        screen.text =
                            "RUHI heard:\n\n$spokenText"
                    } else {
                        screen.text = "RUHI\nCould not understand."
                    }

                    handler.postDelayed({
                        startIfReady()
                    }, 1000)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    )

                    val partialText = matches?.firstOrNull()

                    if (!partialText.isNullOrBlank()) {
                        screen.text =
                            "RUHI hearing:\n\n$partialText"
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

            intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                "bn-IN"
            )

            intent.putExtra(
                RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                true
            )

            intent.putExtra(
                RecognizerIntent.EXTRA_MAX_RESULTS,
                3
            )

            if (Build.VERSION.SDK_INT >= 34) {
                intent.putExtra(
                    RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION,
                    true
                )

                intent.putStringArrayListExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                    arrayListOf("bn-IN", "en-IN", "hi-IN")
                )

                intent.putExtra(
                    RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                    RecognizerIntent.LANGUAGE_SWITCH_BALANCED
                )
            }

            screen.text = "RUHI\nListening to you..."

            recognizer?.startListening(intent)

        } catch (e: Exception) {
            recognitionActive = false
            screen.text =
                "Speech error:\n${e.message}"

            startIfReady()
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

            screen.text = "RUHI\nListening for Rumi..."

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
