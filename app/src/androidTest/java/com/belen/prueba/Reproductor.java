package com.belen.prueba;

import android.app.Activity;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.util.Log;

/** Imita al reproductor de Stremio: acepta ir a una posición, pero no las teclas de adelantar. */
public class Reproductor extends Activity {
    private MediaSession s;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        s = new MediaSession(this, "prueba");
        s.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Capitulo").putLong(MediaMetadata.METADATA_KEY_DURATION, 1976000).build());
        s.setCallback(new MediaSession.Callback() {
            @Override public void onSeekTo(long ms) { Log.i("REPRODUCTOR", "seek " + ms); estado(ms); }
            @Override public void onFastForward() { Log.i("REPRODUCTOR", "tecla adelantar"); }
        });
        estado(60000); s.setActive(true);
    }
    private void estado(long ms) {
        s.setPlaybackState(new PlaybackState.Builder().setActions(772).setState(PlaybackState.STATE_PLAYING, ms, 1f).build());
    }
}
