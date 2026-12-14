package com.khmer.carbrowser

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * "Khmer Radio" for Android Auto.
 *
 * An official Android Auto media app: it works while driving (audio only),
 * shows next to Google Maps in Android Auto's split screen, and can be
 * controlled with the steering-wheel buttons.
 *
 *   Khmer Radio
 *    ├─ ស្តាប់ថ្មីៗ   (recently played)
 *    ├─ វិទ្យុខ្មែរ   (Cambodian + Khmer-language stations)
 *    └─ ពេញនិយមលើពិភពលោក (popular worldwide)
 */
class RadioService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private val io = Executors.newFixedThreadPool(2)
    private val searchResults = ConcurrentHashMap<String, List<Station>>()

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(openApp)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        io.shutdown()
        super.onDestroy()
    }

    // ---- Browse tree ------------------------------------------------------------------

    private fun folder(id: String, titleRes: Int) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(getString(titleRes))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS)
                .build()
        )
        .build()

    private fun Station.toMediaItem() = MediaItem.Builder()
        .setMediaId(STATION_PREFIX + id)
        .setUri(url)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(name)
                .setArtist(subtitle)
                .setArtworkUri(favicon.takeIf { it.startsWith("http") }?.let { Uri.parse(it) })
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                .build()
        )
        .build()

    private fun children(parentId: String): List<MediaItem> = when (parentId) {
        ROOT -> listOf(
            folder(RECENT, R.string.radio_recent),
            folder(KHMER, R.string.radio_khmer),
            folder(WORLD, R.string.radio_world)
        ).filter { it.mediaId != RECENT || RadioRepository.recent(this).isNotEmpty() }
        RECENT -> RadioRepository.recent(this).map { it.toMediaItem() }
        KHMER -> RadioRepository.khmer(this).map { it.toMediaItem() }
        WORLD -> RadioRepository.world(this).map { it.toMediaItem() }
        else -> emptyList()
    }

    /** Runs slow (network) work off the main thread. */
    private fun <T> async(block: () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        io.execute {
            try {
                future.set(block())
            } catch (e: Exception) {
                future.setException(e)
            }
        }
        return future
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(getString(R.string.radio_name))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = async {
            val all = children(parentId)
            val from = (page * pageSize).coerceAtMost(all.size)
            val to = (from + pageSize).coerceAtMost(all.size)
            LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val station = RadioRepository.byId(this@RadioService, mediaId.removePrefix(STATION_PREFIX))
                ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            return Futures.immediateFuture(LibraryResult.ofItem(station.toMediaItem(), null))
        }

        /** Android Auto sends only the station id; give the player the stream address. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> = async {
            mediaItems.map { item ->
                val station = RadioRepository.byId(this@RadioService, item.mediaId.removePrefix(STATION_PREFIX))
                    ?: item.requestMetadata.searchQuery?.let { q -> RadioRepository.search(q).firstOrNull() }
                if (station != null) {
                    RadioRepository.addRecent(this@RadioService, station)
                    station.toMediaItem()
                } else item
            }.toMutableList()
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            io.execute {
                val results = RadioRepository.search(query)
                searchResults[query] = results
                session.notifySearchResultChanged(browser, query, results.size, params)
            }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = async {
            val all = (searchResults[query] ?: RadioRepository.search(query)).map { it.toMediaItem() }
            val from = (page * pageSize).coerceAtMost(all.size)
            val to = (from + pageSize).coerceAtMost(all.size)
            LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params)
        }
    }

    companion object {
        private const val ROOT = "root"
        private const val RECENT = "recent"
        private const val KHMER = "khmer"
        private const val WORLD = "world"
        private const val STATION_PREFIX = "st:"
    }
}
