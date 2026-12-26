package com.cockpitf30.system

import android.content.ContentValues
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Display
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Grabación de la pantalla de la radio a MP4 (H.264 + AAC), para grabar la demo desde la propia app.
 *
 * Vídeo: una pantalla virtual de MediaProjection pinta en la superficie de entrada del codificador.
 * Sonido (Android 10+): captura de lo que suena por el altavoz con AudioPlaybackCapture: la voz de
 * Athoox, la radio por internet y el sonido de la intro (todo usa USAGE_MEDIA). No graba el
 * micrófono. Si la captura de sonido no arranca, el vídeo se graba igual, sin sonido.
 *
 * El MP4 se escribe en la carpeta privada de la app y al terminar se copia a Películas/Athoox.
 */
object ScreenRecorder {
    @Volatile var recording = false
        private set

    /** Dónde quedó el último vídeo (texto para enseñar), o el error. */
    @Volatile var lastResult: String? = null
        private set

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var video: MediaCodec? = null
    private var audio: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var inputSurface: Surface? = null
    private var muxer: MediaMuxer? = null
    private var file: File? = null
    private var videoThread: Thread? = null
    private var audioThread: Thread? = null
    private val lock = Object()
    private var videoTrack = -1
    private var audioTrack = -1
    private var muxerStarted = false
    private var withAudio = false
    private var t0Us = 0L
    private val pending = ArrayList<Triple<Boolean, ByteBuffer, MediaCodec.BufferInfo>>()

    fun start(context: Context, mp: MediaProjection): Boolean {
        if (recording) return true
        lastResult = null
        val app = context.applicationContext
        return runCatching {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
            // El codificador quiere medidas pares (mejor múltiplos de 16).
            val w = metrics.widthPixels / 16 * 16
            val h = metrics.heightPixels / 16 * 16
            val out = File(app.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: app.filesDir, "demo-${stamp()}.mp4")
            file = out
            projection = mp
            // Android 14 exige registrar el aviso antes de crear la pantalla virtual (en la radio no hace falta).
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { if (recording) com.cockpitf30.assistant.VoiceAssistant.note("grabación: el sistema paró la captura") }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
            synchronized(lock) { videoTrack = -1; audioTrack = -1; muxerStarted = false; pending.clear() }
            muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val vc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            // 1.0.118: con 2,5 Mb/s en perfil básico y una imagen clave cada 2 s, el codificador de la radio
            // daba 145 MB de vídeo pastoso (el vídeo del cuadro se mueve mucho y se comía los bits). Ahora:
            // perfil High si lo tiene (≈30 % más eficiente), una imagen clave cada 5 s (son las que más
            // pesan) y más caudal. Lo elegido queda en Diagnóstico para afinarlo con datos de la radio.
            val caps = runCatching { vc.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC) }.getOrNull()
            val high = caps?.profileLevels?.any { it.profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh } == true
            val cbr = caps?.encoderCapabilities?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR) == true
            val vbr = caps?.encoderCapabilities?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) == true
            val vf = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE)
                // VBR reparte: poco en las pantallas quietas y más cuando se mueve el cuadro.
                if (vbr || !cbr) setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 5)
                if (high) {
                    setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                    setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel41)
                }
                // Si la pantalla no cambia, repite el último fotograma (si no, el vídeo «se congela» raro).
                setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
            }
            runCatching { vc.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }.onFailure {
                // Si no acepta el perfil High, como antes (básico).
                vf.removeKey(MediaFormat.KEY_PROFILE); vf.removeKey(MediaFormat.KEY_LEVEL)
                vc.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            com.cockpitf30.assistant.VoiceAssistant.note("grabación: ${vc.name}, ${if (high) "High" else "básico"}, ${VIDEO_BITRATE / 1_000_000} Mb/s ${if (vbr || !cbr) "VBR" else "CBR"}")
            inputSurface = vc.createInputSurface()
            vc.start()
            video = vc

            withAudio = Build.VERSION.SDK_INT >= 29 && startAudio(app, mp)
            t0Us = System.nanoTime() / 1000
            display = mp.createVirtualDisplay("athoox-demo", w, h, metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, inputSurface, null, null)
            recording = true
            videoThread = Thread({ drainLoop(vc, isVideo = true) }, "rec-video").apply { start() }
            if (withAudio) audioThread = Thread({ audioLoop() }, "rec-audio").apply { start() }
            com.cockpitf30.assistant.VoiceAssistant.note("grabación: empieza ${w}x$h ${if (withAudio) "con" else "sin"} sonido")
            true
        }.getOrElse {
            com.cockpitf30.assistant.VoiceAssistant.note("grabación: no arranca (${it.javaClass.simpleName}: ${it.message})")
            lastResult = "No se pudo grabar: ${it.message}"
            release()
            false
        }
    }

    private fun startAudio(app: Context, mp: MediaProjection): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return runCatching {
            val config = AudioPlaybackCaptureConfiguration.Builder(mp)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
            val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(maxOf(min * 2, 8192))
                .setAudioPlaybackCaptureConfig(config).build()
            check(rec.state == AudioRecord.STATE_INITIALIZED) { "AudioRecord sin iniciar" }
            val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val ac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            ac.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            ac.start()
            rec.startRecording()
            audioRecord = rec
            audio = ac
            true
        }.getOrElse {
            app.let { _ -> com.cockpitf30.assistant.VoiceAssistant.note("grabación: sin sonido (${it.javaClass.simpleName}: ${it.message})") }
            runCatching { audioRecord?.release() }
            audioRecord = null
            false
        }
    }

    /** Lee el sonido capturado, lo pasa al codificador AAC y saca lo codificado. */
    private fun audioLoop() {
        val rec = audioRecord ?: return
        val ac = audio ?: return
        val buf = ByteArray(4096)
        var sentEos = false
        try {
            while (true) {
                if (!sentEos) {
                    val idx = ac.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        if (!recording) {
                            ac.queueInputBuffer(idx, 0, 0, nowUs(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sentEos = true
                        } else {
                            val n = rec.read(buf, 0, buf.size)
                            val inBuf = ac.getInputBuffer(idx)!!
                            inBuf.clear()
                            val len = if (n > 0) minOf(n, inBuf.remaining()) else 0
                            inBuf.put(buf, 0, len)
                            // Marca de tiempo del principio del bloque (16 bits estéreo = 4 bytes por muestra).
                            val pts = nowUs() - len / 4 * 1_000_000L / SAMPLE_RATE
                            ac.queueInputBuffer(idx, 0, len, pts.coerceAtLeast(0), 0)
                        }
                    }
                }
                if (drainOnce(ac, isVideo = false)) break
            }
        } catch (e: Exception) {
            com.cockpitf30.assistant.VoiceAssistant.note("grabación: fallo de sonido (${e.message})")
        }
    }

    private fun drainLoop(codec: MediaCodec, isVideo: Boolean) {
        try {
            while (true) {
                if (!recording && isVideo && !eosSent) { runCatching { codec.signalEndOfInputStream() }; eosSent = true }
                if (drainOnce(codec, isVideo)) break
            }
        } catch (e: Exception) {
            com.cockpitf30.assistant.VoiceAssistant.note("grabación: fallo de vídeo (${e.message})")
        }
    }

    @Volatile private var eosSent = false

    /** Saca lo que haya codificado; true al llegar al final del flujo. */
    private fun drainOnce(codec: MediaCodec, isVideo: Boolean): Boolean {
        val info = MediaCodec.BufferInfo()
        val idx = codec.dequeueOutputBuffer(info, 10_000)
        when {
            idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> synchronized(lock) {
                val m = muxer ?: return true
                if (isVideo) videoTrack = m.addTrack(codec.outputFormat) else audioTrack = m.addTrack(codec.outputFormat)
                if (videoTrack >= 0 && (!withAudio || audioTrack >= 0) && !muxerStarted) {
                    m.start()
                    muxerStarted = true
                    for ((v, b, i) in pending) m.writeSampleData(if (v) videoTrack else audioTrack, b, i)
                    pending.clear()
                }
            }
            idx >= 0 -> {
                val out = codec.getOutputBuffer(idx)
                val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                if (out != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    info.presentationTimeUs -= t0Us
                    if (info.presentationTimeUs >= 0) synchronized(lock) {
                        val m = muxer
                        if (m != null && muxerStarted) m.writeSampleData(if (isVideo) videoTrack else audioTrack, out, info)
                        else if (pending.size < 300) {
                            val copy = ByteBuffer.allocate(info.size)
                            out.position(info.offset); out.limit(info.offset + info.size); copy.put(out); copy.flip()
                            pending.add(Triple(isVideo, copy, MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) }))
                        }
                    }
                }
                codec.releaseOutputBuffer(idx, false)
                if (eos) return true
            }
        }
        return false
    }

    /**
     * Para la grabación y copia el vídeo a Películas/Athoox. Bloquea hasta unos segundos mientras
     * los codificadores vacían lo que les queda: llamarla fuera del hilo principal.
     */
    fun stop(context: Context): String? {
        if (!recording) return lastResult
        recording = false
        runCatching { display?.release() }
        display = null
        runCatching { videoThread?.join(4_000) }
        runCatching { audioThread?.join(4_000) }
        val started = synchronized(lock) { muxerStarted }
        release()
        val f = file
        file = null
        lastResult = if (f == null || !started || !f.exists() || f.length() < 1024) {
            f?.delete()
            "No se guardó el vídeo (no llegó a grabarse nada)"
        } else {
            val secs = ((nowUs() - t0Us) / 1_000_000L).coerceAtLeast(1L)
            com.cockpitf30.assistant.VoiceAssistant.note("grabación: ${f.length() / 1_000_000} MB en ${secs} s (${f.length() * 8 / secs / 1000} kb/s de media)")
            publish(context.applicationContext, f)
        }
        com.cockpitf30.assistant.VoiceAssistant.note("grabación: $lastResult")
        return lastResult
    }

    private fun release() {
        recording = false
        runCatching { display?.release() }; display = null
        runCatching { audioRecord?.stop() }; runCatching { audioRecord?.release() }; audioRecord = null
        runCatching { video?.stop() }; runCatching { video?.release() }; video = null
        runCatching { audio?.stop() }; runCatching { audio?.release() }; audio = null
        runCatching { inputSurface?.release() }; inputSurface = null
        synchronized(lock) {
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            muxer = null
            muxerStarted = false
            pending.clear()
        }
        runCatching { projection?.stop() }; projection = null
        videoThread = null; audioThread = null; eosSent = false
    }

    /** Copia el MP4 a Películas/Athoox (galería). Si no puede, lo deja en la carpeta de la app. */
    private fun publish(app: Context, f: File): String {
        if (Build.VERSION.SDK_INT < 29) return "Vídeo guardado en ${f.absolutePath}"
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, f.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Athoox")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = app.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("sin URI")
            resolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            f.delete()
            "Vídeo guardado en Películas/Athoox/${f.name}"
        }.getOrElse { "Vídeo guardado en ${f.absolutePath} (no se pudo pasar a Películas: ${it.message})" }
    }

    private fun nowUs() = System.nanoTime() / 1000
    private fun stamp() = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    private const val SAMPLE_RATE = 44_100
    private const val VIDEO_BITRATE = 5_000_000
}
