package com.ruhi.assistant

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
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

    private var spotter: KeywordSpotter? = null
    private var stream: OnlineStream? = null

    private var modelReady = false
    private var permissionGranted = false

    @Volatile
    private var listening = false

    private var audioRecord: AudioRecord? = null
    private var recordingThread: Thread? = null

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

    private fun startIfReady() {
        if (modelReady && permissionGranted && !listening) {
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
                grantResults[0] == PackageManager.PERMISSION_GRANTED

            if (permissionGranted) {
                startIfReady()
            } else {
                screen.text = "Microphone permission is needed."
            }
        }
    }

    private fun startListening() {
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

                while (listening) {
                    val count = recorder.read(
                        buffer, 0, buffer.size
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
                                currentSpotter.getResult(currentStream).keyword

                            if (keyword.isNotBlank()) {
                                currentSpotter.reset(currentStream)

                                runOnUiThread {
                                    screen.text = "হ্যাঁ, বলো!"

                                    tts?.speak(
                                        "হ্যাঁ, বলো!",
                                        TextToSpeech.QUEUE_FLUSH,
                                        null,
                                        "ruhi_response"
                                    )
                                }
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
            screen.text = "Audio error:\n${e.message}"
        }
    }

    override fun onDestroy() {
        listening = false

        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }

        try {
            recordingThread?.join(500)
        } catch (_: InterruptedException) {
        }

        audioRecord?.release()
        audioRecord = null

        stream?.release()
        spotter?.release()

        tts?.shutdown()

        super.onDestroy()
    }
}
