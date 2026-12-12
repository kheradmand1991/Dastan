package org.example.dastan;

import android.content.Intent;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

public class DastanPlaybackService extends MediaSessionService {
    public static final String ACTION_PLAY = "org.example.dastan.PLAY";
    public static final String ACTION_PAUSE = "org.example.dastan.PAUSE";
    public static final String ACTION_STOP = "org.example.dastan.STOP";
    public static volatile DastanPlaybackService instance;

    private ExoPlayer player;
    private MediaSession mediaSession;
    private volatile boolean ended = false;

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        player = new ExoPlayer.Builder(this).build();
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) ended = true;
            }
        });
        mediaSession = new MediaSession.Builder(this, player).build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_PLAY.equals(action)) {
                String uri = intent.getStringExtra("uri");
                String name = intent.getStringExtra("name");
                long position = intent.getLongExtra("position", 0);
                if (uri != null) {
                    MediaItem item = new MediaItem.Builder()
                            .setUri(Uri.parse(uri)).setMimeType(MimeTypes.AUDIO_MPEG)
                            .setMediaMetadata(new MediaMetadata.Builder().setTitle("داستان " + name).build()).build();
                    player.setMediaItem(item); player.prepare(); player.seekTo(position); player.play(); ended = false;
                }
            } else if (ACTION_PAUSE.equals(action)) {
                player.pause();
            } else if (ACTION_STOP.equals(action)) {
                player.stop(); ended = false;
            }
        }
        return super.onStartCommand(intent, flags, startId);
    }

    public double positionSeconds() { return player == null ? 0 : player.getCurrentPosition() / 1000.0; }
    public double durationSeconds() { return player == null || player.getDuration() < 0 ? 0 : player.getDuration() / 1000.0; }
    public boolean isPlaying() { return player != null && player.isPlaying(); }
    public boolean consumeEnded() { boolean value = ended; ended = false; return value; }

    @Nullable @Override public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) { return mediaSession; }

    @Override public void onDestroy() {
        instance = null;
        if (mediaSession != null) mediaSession.release();
        if (player != null) player.release();
        super.onDestroy();
    }
}
