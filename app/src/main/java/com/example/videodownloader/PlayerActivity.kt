package com.example.videodownloader

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Built-in player powered by LibVLC (the engine of VLC), so it plays practically any
 * video or audio format: mp4, mkv, webm, avi, flv, mp3, opus, m4a...
 */
class PlayerActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_TITLE = "title"

        fun open(context: Context, uri: Uri, mime: String?, title: String?) {
            val intent = Intent(context, PlayerActivity::class.java)
                .setDataAndType(uri, mime)
                .putExtra(EXTRA_TITLE, title)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(intent)
        }
    }

    private var libVlc: LibVLC? = null
    private var player: MediaPlayer? = null
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var videoLayout: VLCVideoLayout? = null
    private var viewsAttached = false
    /** Media is loaded but waits for the video surface; starting earlier gives sound without picture. */
    private var pendingPlay = false
    private var currentUri: Uri? = null
    /** stop()/open in LibVLC can block for a while, so they run here instead of the UI thread. */
    private val vlcThread: ExecutorService = Executors.newSingleThreadExecutor()
    /** Set once a video output (picture) has been created for the current file. */
    private var videoOutputSeen = false
    private var autoFallbackDone = false

    private var title by mutableStateOf("")
    private var isAudio by mutableStateOf(false)
    private var isPlaying by mutableStateOf(false)
    private var ended by mutableStateOf(false)
    private var position by mutableLongStateOf(0L)
    private var length by mutableLongStateOf(0L)
    private var error by mutableStateOf<String?>(null)
    /** Hardware (fast) decoding; can be switched off if a phone shows a black picture. */
    private var hwDecoding by mutableStateOf(true)
    /** File is opening / buffering: show a spinner. */
    private var loading by mutableStateOf(true)
    private var speed by mutableFloatStateOf(1f)
    private var scaleIndex by mutableIntStateOf(0)
    private var landscape by mutableStateOf(false)

    private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    private val scales = listOf(
        MediaPlayer.ScaleType.SURFACE_BEST_FIT to "Вписать",
        MediaPlayer.ScaleType.SURFACE_FILL to "Заполнить",
        MediaPlayer.ScaleType.SURFACE_16_9 to "16:9"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Same spirit as the VLC app: let late frames be dropped so the picture keeps up with the
        // sound, and use a lighter loop filter so heavy videos decode fast enough in software.
        val vlc = LibVLC(
            this,
            arrayListOf("--audio-time-stretch", "--avcodec-skiploopfilter", "1", "--avcodec-skip-frame", "0")
        )
        val mp = MediaPlayer(vlc)
        libVlc = vlc
        player = mp
        // The video surface exists from the start, so it can be attached before playback begins
        videoLayout = VLCVideoLayout(this)
        mp.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Playing -> {
                    isPlaying = true
                    ended = false
                    loading = false
                    // keep the chosen speed and frame mode after (re)opening a file
                    mp.rate = speed
                    mp.videoScale = scales[scaleIndex].first
                }
                MediaPlayer.Event.Buffering -> if (event.buffering >= 100f) loading = false
                MediaPlayer.Event.Paused, MediaPlayer.Event.Stopped -> isPlaying = false
                MediaPlayer.Event.EndReached -> {
                    isPlaying = false
                    ended = true
                    position = length
                }
                MediaPlayer.Event.TimeChanged -> {
                    position = event.timeChanged
                    loading = false
                    checkPicture()
                }
                MediaPlayer.Event.Vout -> if (event.voutCount > 0) videoOutputSeen = true
                MediaPlayer.Event.LengthChanged -> length = event.lengthChanged
                MediaPlayer.Event.EncounteredError -> {
                    loading = false
                    error = "Не удалось воспроизвести этот файл"
                }
            }
        }

        load(intent)

        setContent {
            AppTheme {
                PlayerScreen()
            }
        }

        // Full-screen: hide status and navigation bars (swipe from the edge shows them briefly)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        load(intent)
    }

    private fun load(intent: Intent) {
        if (player == null) return
        val uri = intent.data
        error = null
        ended = false
        position = 0L
        length = 0L
        if (uri == null) {
            error = "Файл не указан"
            return
        }
        val mime = intent.type ?: contentResolver.getType(uri) ?: ""
        isAudio = mime.startsWith("audio")
        title = intent.getStringExtra(EXTRA_TITLE) ?: displayName(uri) ?: "Видео"
        currentUri = uri
        autoFallbackDone = false
        openMedia(uri, startMs = 0L)
    }

    /** (Re)opens the file with the current decoder setting, optionally from a given position. */
    private fun openMedia(uri: Uri, startMs: Long) {
        val mp = player ?: return
        val vlc = libVlc ?: return
        val hw = hwDecoding
        error = null
        ended = false
        loading = true
        videoOutputSeen = false
        vlcThread.execute {
            try {
                mp.stop()
                fileDescriptor?.close()
                val fd = contentResolver.openFileDescriptor(uri, "r")
                    ?: throw IllegalStateException("no descriptor")
                fileDescriptor = fd
                val media = Media(vlc, fd.fileDescriptor)
                media.setHWDecoderEnabled(hw, false) // false = fall back to software if needed
                if (startMs > 0) media.addOption(":start-time=" + startMs / 1000.0)
                mp.media = media
                media.release()
                runOnUiThread {
                    // Start only once the video surface is attached, otherwise VLC plays sound only
                    if (viewsAttached) vlcThread.execute { mp.play() } else pendingPlay = true
                }
            } catch (_: Exception) {
                runOnUiThread { error = "Не удалось открыть файл" }
            }
        }
    }

    /**
     * Safety net: if a video has been playing for a couple of seconds but no picture was
     * created (some phones' hardware decoders), reopen it with the software decoder.
     */
    private fun checkPicture() {
        if (isAudio || !hwDecoding || autoFallbackDone || videoOutputSeen) return
        if (position < 2500) return
        autoFallbackDone = true
        toggleDecoder()
    }

    private fun toggleDecoder() {
        val uri = currentUri ?: return
        val pos = player?.time ?: 0L
        hwDecoding = !hwDecoding
        openMedia(uri, pos)
    }

    private fun displayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) {
        uri.lastPathSegment
    }

    private fun attachViews() {
        val layout = videoLayout ?: return
        val mp = player ?: return
        if (!viewsAttached) {
            // TextureView output: works reliably with hardware decoding inside a Compose screen
            mp.attachViews(layout, null, false, true)
            viewsAttached = true
        }
        if (pendingPlay) {
            pendingPlay = false
            vlcThread.execute { mp.play() }
        }
    }

    override fun onStart() {
        super.onStart()
        attachViews()
    }

    override fun onStop() {
        super.onStop()
        player?.let {
            it.pause()
            if (viewsAttached) it.detachViews()
        }
        viewsAttached = false
    }

    override fun onDestroy() {
        super.onDestroy()
        val mp = player
        val vlc = libVlc
        val fd = fileDescriptor
        player = null
        libVlc = null
        fileDescriptor = null
        mp?.setEventListener(null)
        // Stopping can block, so release everything on the VLC thread
        vlcThread.execute {
            try {
                mp?.stop()
                mp?.release()
                vlc?.release()
                fd?.close()
            } catch (_: Exception) {
            }
        }
        vlcThread.shutdown()
    }

    private fun togglePlay() {
        val mp = player ?: return
        when {
            ended -> vlcThread.execute {
                mp.stop()
                mp.play()
            }
            mp.isPlaying -> mp.pause()
            else -> mp.play()
        }
    }

    private fun seekBy(ms: Long) {
        val mp = player ?: return
        if (length <= 0) return
        mp.time = (mp.time + ms).coerceIn(0L, length)
        position = mp.time
    }

    private fun nextSpeed() {
        val i = speeds.indexOf(speed).let { if (it < 0) 2 else it }
        speed = speeds[(i + 1) % speeds.size]
        player?.rate = speed
    }

    private fun nextScale() {
        scaleIndex = (scaleIndex + 1) % scales.size
        player?.videoScale = scales[scaleIndex].first
    }

    private fun toggleOrientation() {
        landscape = !landscape
        requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    @Composable
    private fun PlayerScreen() {
        var controlsVisible by remember { mutableStateOf(true) }
        var dragging by remember { mutableStateOf(false) }
        var dragValue by remember { mutableFloatStateOf(0f) }
        var feedback by remember { mutableStateOf<String?>(null) }
        /** -1 = left side, 1 = right side, 0 = top centre (settings) */
        var feedbackSide by remember { mutableIntStateOf(0) }
        var feedbackTick by remember { mutableIntStateOf(0) }

        // Hide the controls after a few seconds of playback (tap the screen to show them again)
        LaunchedEffect(controlsVisible, isPlaying, dragging, feedbackTick) {
            if (controlsVisible && isPlaying && !dragging && !isAudio) {
                delay(4000)
                controlsVisible = false
            }
        }
        // Short hint after double-tap seek / speed / frame changes
        LaunchedEffect(feedbackTick) {
            if (feedback != null) {
                delay(900)
                feedback = null
            }
        }
        fun showFeedback(text: String, side: Int = 0) {
            feedback = text
            feedbackSide = side
            feedbackTick++
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            val left = offset.x < size.width / 2
                            seekBy(if (left) -10_000 else 10_000)
                            showFeedback(if (left) "−10 с" else "+10 с", if (left) -1 else 1)
                        }
                    )
                }
        ) {
            AndroidView(
                factory = { _ ->
                    val layout = videoLayout!!
                    (layout.parent as? ViewGroup)?.removeView(layout)
                    layout
                },
                modifier = Modifier.fillMaxSize()
            )

            if (isAudio) {
                // Cover + title sit above the centre controls so nothing overlaps
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = (-170).dp)
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(120.dp).clip(CircleShape).background(BrandGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_music),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(56.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (loading && error == null) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center).size(56.dp))
            }

            error?.let {
                Text(
                    it,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp)
                )
            }

            // Double-tap / setting feedback bubble
            feedback?.let {
                // Seek hints sit above the centre buttons; setting hints sit under the top bar
                Box(
                    modifier = Modifier
                        .align(
                            when (feedbackSide) {
                                -1 -> Alignment.CenterStart
                                1 -> Alignment.CenterEnd
                                else -> Alignment.TopCenter
                            }
                        )
                        .offset(y = if (feedbackSide == 0) 88.dp else (-80).dp)
                        .padding(horizontal = 40.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(it, color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
            }

            AnimatedVisibility(
                visible = controlsVisible || error != null || !isPlaying,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(Modifier.fillMaxSize()) {
                    // ---- Top: back, title, settings ----
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                            .safeDrawingPadding()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { finish() }) {
                            Icon(painterResource(R.drawable.ic_back), contentDescription = "Назад", tint = Color.White)
                        }
                        Text(
                            title,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (!isAudio) {
                            IconButton(onClick = {
                                nextScale()
                                showFeedback(scales[scaleIndex].second)
                            }) {
                                Icon(painterResource(R.drawable.ic_aspect), contentDescription = "Кадр", tint = Color.White)
                            }
                            IconButton(onClick = { toggleOrientation() }) {
                                Icon(painterResource(R.drawable.ic_rotate), contentDescription = "Повернуть", tint = Color.White)
                            }
                        }
                    }

                    // ---- Centre: −10 s, play/pause, +10 s ----
                    if (!loading || error != null) {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(28.dp)
                        ) {
                            RoundIcon(R.drawable.ic_rewind, "−10 с", 56.dp, enabled = length > 0) { seekBy(-10_000) }
                            RoundIcon(
                                when {
                                    ended -> R.drawable.ic_replay
                                    isPlaying -> R.drawable.ic_pause
                                    else -> R.drawable.ic_play
                                },
                                if (isPlaying) "Пауза" else "Играть",
                                76.dp,
                                filled = true
                            ) { togglePlay() }
                            RoundIcon(R.drawable.ic_forward, "+10 с", 56.dp, enabled = length > 0) { seekBy(10_000) }
                        }
                    }

                    // ---- Bottom: time, slider, speed / decoder ----
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                            .safeDrawingPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        val shown = if (dragging) dragValue.toLong() else position
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(formatTime(shown), color = Color.White, style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = if (length > 0) shown.coerceIn(0L, length).toFloat() else 0f,
                                onValueChange = {
                                    dragging = true
                                    dragValue = it
                                },
                                onValueChangeFinished = {
                                    player?.time = dragValue.toLong()
                                    position = dragValue.toLong()
                                    dragging = false
                                },
                                valueRange = 0f..(if (length > 0) length.toFloat() else 1f),
                                enabled = length > 0,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = BrandCyan,
                                    inactiveTrackColor = Color(0x55FFFFFF)
                                ),
                                modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
                            )
                            Text(formatTime(length), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Chip(R.drawable.ic_speed, formatSpeed(speed)) {
                                nextSpeed()
                                showFeedback("Скорость " + formatSpeed(speed))
                            }
                            Spacer(Modifier.width(8.dp))
                            if (!isAudio) {
                                // If the picture is black or stutters on some phone, switch the decoder
                                Chip(null, if (hwDecoding) "Декодер: HW" else "Декодер: SW") { toggleDecoder() }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun RoundIcon(
        icon: Int,
        description: String,
        size: Dp,
        filled: Boolean = false,
        enabled: Boolean = true,
        onClick: () -> Unit
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(if (filled) BrandGradient else SolidColor(Color(0x66000000)))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(icon),
                contentDescription = description,
                tint = if (enabled) Color.White else Color(0x66FFFFFF),
                modifier = Modifier.size(size * 0.5f)
            )
        }
    }

    @Composable
    private fun Chip(icon: Int?, text: String, onClick: () -> Unit) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0x33FFFFFF))
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun formatSpeed(s: Float): String =
    (if (s % 1f == 0f) s.toInt().toString() else s.toString().trimEnd('0')) + "×"

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
