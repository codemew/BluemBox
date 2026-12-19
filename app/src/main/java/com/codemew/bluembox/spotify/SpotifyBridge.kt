package com.codemew.bluembox.spotify

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NowPlaying(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val art: Bitmap? = null,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val positionUpdatedAt: Long = 0,
    val speed: Float = 1f,
)

/**
 * Shows what Spotify is playing and lets the user control it from the party screen.
 * Music still comes from the Spotify app itself - we only follow its media session.
 */
class SpotifyBridge(private val context: Context) {
    private val msm = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, MediaListenerService::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null

    private val _nowPlaying = MutableStateFlow(NowPlaying())
    val nowPlaying: StateFlow<NowPlaying> = _nowPlaying.asStateFlow()

    private val _hasAccess = MutableStateFlow(false)
    val hasAccess: StateFlow<Boolean> = _hasAccess.asStateFlow()

    val isInstalled: Boolean
        get() = try { context.packageManager.getPackageInfo(SPOTIFY, 0); true } catch (_: PackageManager.NameNotFoundException) { false }

    val spotifyUid: Int?
        get() = try { context.packageManager.getApplicationInfo(SPOTIFY, 0).uid } catch (_: PackageManager.NameNotFoundException) { null }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> attach(list) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() { controller = null; publish() }
    }

    /** Call whenever the app returns to the foreground (access may have been granted meanwhile). */
    fun refresh() {
        val granted = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        if (granted && !_hasAccess.value) {
            try {
                msm.addOnActiveSessionsChangedListener(sessionsListener, listener, main)
            } catch (_: SecurityException) {}
        }
        _hasAccess.value = granted
        if (granted) {
            try { attach(msm.getActiveSessions(listener)) } catch (_: SecurityException) { _hasAccess.value = false }
        }
    }

    private fun attach(list: List<MediaController>?) {
        val c = list?.firstOrNull { it.packageName == SPOTIFY }
        if (c?.sessionToken == controller?.sessionToken) { publish(); return }
        controller?.unregisterCallback(callback)
        controller = c
        c?.registerCallback(callback, main)
        publish()
    }

    private fun publish() {
        val c = controller
        if (c == null) { _nowPlaying.value = NowPlaying(); return }
        val m = c.metadata
        val s = c.playbackState
        _nowPlaying.value = NowPlaying(
            title = m?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = m?.getString(MediaMetadata.METADATA_KEY_ARTIST),
            album = m?.getString(MediaMetadata.METADATA_KEY_ALBUM),
            art = m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ART),
            isPlaying = s?.state == PlaybackState.STATE_PLAYING,
            durationMs = m?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
            positionMs = s?.position ?: 0,
            positionUpdatedAt = s?.lastPositionUpdateTime ?: 0,
            speed = s?.playbackSpeed ?: 1f,
        )
    }

    fun playPause() {
        val c = controller ?: return openSpotify()
        if (_nowPlaying.value.isPlaying) c.transportControls.pause() else c.transportControls.play()
    }
    fun pause() { controller?.transportControls?.pause() }
    fun next() { controller?.transportControls?.skipToNext() }
    fun previous() { controller?.transportControls?.skipToPrevious() }

    fun openSpotify() {
        val intent = context.packageManager.getLaunchIntentForPackage(SPOTIFY)
            ?: Intent(Intent.ACTION_VIEW, "market://details?id=$SPOTIFY".toUri())
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(intent) } catch (_: Exception) {}
    }

    fun accessSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object { const val SPOTIFY = "com.spotify.music" }
}
