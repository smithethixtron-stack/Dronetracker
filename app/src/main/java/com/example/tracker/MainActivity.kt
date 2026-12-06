package com.example.tracker

import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.TextureView
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    companion object {
        const val ANA_W = 320
        const val ANA_H = 180
        const val FRAME_DELAY_MS = 80L
        const val DEAD_ZONE = 0.04f
        const val GAIN_PAN = 30f
        const val GAIN_TILT = 25f
        const val MAX_STEP = 6f
        const val SEND_INTERVAL_MS = 100L
    }

    private lateinit var player: ExoPlayer
    private lateinit var video: TextureView
    private lateinit var overlay: OverlayView
    private lateinit var rtspInput: EditText
    private lateinit var espInput: EditText
    private lateinit var connectBtn: Button
    private lateinit var lockBtn: Button
    private lateinit var status: TextView
    private lateinit var angles: TextView

    private val tracker = Tracker()
    private val esp = EspClient()
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private val handler = Handler(Looper.getMainLooper())

    @Volatile private var pendingLock: RectF? = null
    @Volatile private var pendingReset = false
    @Volatile private var pan = 90f
    @Volatile private var tilt = 90f
    private var lastSend = 0L
    private var lastFound = false
    private var running = false
    private var openCvReady = false

    private val loop = object : Runnable {
        override fun run() {
            if (!running) return
            processFrame()
            handler.postDelayed(this, FRAME_DELAY_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        openCvReady = OpenCVLoader.initLocal()

        video = findViewById(R.id.video)
        overlay = findViewById(R.id.overlay)
        rtspInput = findViewById(R.id.rtspInput)
        espInput = findViewById(R.id.espInput)
        connectBtn = findViewById(R.id.connectBtn)
        lockBtn = findViewById(R.id.lockBtn)
        status = findViewById(R.id.status)
        angles = findViewById(R.id.angles)

        rtspInput.setText("rtsp://192.168.1.64:554/Streaming/Channels/101")
        espInput.setText("192.168.4.1")

        player = ExoPlayer.Builder(this).build()
        player.setVideoTextureView(video)

        connectBtn.setOnClickListener { if (running) disconnect() else connect() }

        lockBtn.setOnClickListener {
            if (tracker.isActive) pendingReset = true
            else status.text = "Tap the object on screen"
        }

        overlay.setOnTouchListener { v, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                val nx = e.x / v.width
                val ny = e.y / v.height
                pendingLock = RectF(nx - 0.1f, ny - 0.15f, nx + 0.1f, ny + 0.15f)
                status.text = "LOCKING..."
            }
            true
        }

        if (!openCvReady) status.text = "OpenCV failed to load"
    }

    private fun connect() {
        esp.baseUrl = "http://${espInput.text}"
        player.setMediaSource(
            RtspMediaSource.Factory()
                .setForceUseRtpTcp(true)
                .createMediaSource(MediaItem.fromUri(rtspInput.text.toString()))
        )
        player.prepare()
        player.playWhenReady = true
        running = true
        connectBtn.text = "DISCONNECT"
        status.text = "Tap the object to lock"
        handler.post(loop)
    }

    private fun disconnect() {
        running = false
        handler.removeCallbacks(loop)
        player.stop()
        tracker.reset()
        esp.setLock(false)
        connectBtn.text = "CONNECT"
        status.text = "Disconnected"
        overlay.box = null
        overlay.invalidate()
    }

    private fun processFrame() {
        if (!openCvReady) return
        if (!busy.compareAndSet(false, true)) return
        val bmp = video.getBitmap(ANA_W, ANA_H)
        if (bmp == null) { busy.set(false); return }

        worker.execute {
            try {
                val rgba = Mat()
                val gray = Mat()
                Utils.bitmapToMat(bmp, rgba)
                Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
                bmp.recycle()

                if (pendingReset) { pendingReset = false; tracker.reset() }
                pendingLock?.let { r ->
                    pendingLock = null
                    tracker.lock(gray, Rect(
                        (r.left * ANA_W).toInt(), (r.top * ANA_H).toInt(),
                        (r.width() * ANA_W).toInt(), (r.height() * ANA_H).toInt()
                    ))
                }

                val res = if (tracker.isActive) tracker.update(gray) else null
                rgba.release()
                gray.release()

                if (res != null && res.found) driveServos(res.cx, res.cy)
                handler.post { onTrackResult(res) }
            } finally {
                busy.set(false)
            }
        }
    }

    private fun driveServos(cx: Float, cy: Float) {
        val ex = cx - 0.5f
        val ey = cy - 0.5f
        if (abs(ex) > DEAD_ZONE) {
            pan = (pan - (ex * GAIN_PAN).coerceIn(-MAX_STEP, MAX_STEP)).coerceIn(0f, 180f)
        }
        if (abs(ey) > DEAD_ZONE) {
            tilt = (tilt + (ey * GAIN_TILT).coerceIn(-MAX_STEP, MAX_STEP)).coerceIn(30f, 150f)
        }
        val now = System.currentTimeMillis()
        if (now - lastSend > SEND_INTERVAL_MS) {
            lastSend = now
            esp.move(pan.roundToInt(), tilt.roundToInt())
        }
    }

    private fun onTrackResult(res: Tracker.Result?) {
        val found = res?.found == true
        if (found != lastFound) {
            lastFound = found
            esp.setLock(found)
        }

        when {
            found -> {
                overlay.box = res!!.box
                status.text = "LOCKED"
                status.setTextColor(0xFF00E5A0.toInt())
                lockBtn.text = "UNLOCK"
            }
            tracker.isActive -> {
                overlay.box = null
                status.text = "SEARCHING..."
                status.setTextColor(0xFFFFB020.toInt())
                lockBtn.text = "UNLOCK"
            }
            else -> {
                overlay.box = null
                status.text = if (running) "Lost. Tap the object to re-lock" else "Disconnected"
                status.setTextColor(0xFF9AA5B1.toInt())
                lockBtn.text = "TAP TO LOCK"
            }
        }
        angles.text = "PAN ${pan.roundToInt()}° TILT ${tilt.roundToInt()}°"
        overlay.invalidate()
    }

    override fun onDestroy() {
        super.onDestroy()
        running = false
        handler.removeCallbacksAndMessages(null)
        player.release()
        worker.shutdown()
    }
}