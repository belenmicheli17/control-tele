package com.belen.controltele;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Looper;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Corre EN LA TELE (con app_process, no como app instalada) y salta dentro de lo que se
 * está reproduciendo. Hace falta porque Stremio ignora las teclas de adelantar y retroceder,
 * pero acepta que le pidan una posición. Se cierra solo cuando se corta la conexión.
 */
public class Servidor {
    private static long objetivo, pedidoEn;
    private static String deQuien = "";

    public static void main(String[] args) {
        try {
            Looper.prepareMainLooper();
            Class<?> hilo = Class.forName("android.app.ActivityThread");
            Context c = (Context) hilo.getMethod("getSystemContext").invoke(hilo.getMethod("systemMain").invoke(null));
            MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            BufferedReader entrada = new BufferedReader(new InputStreamReader(System.in));
            decir("LISTO");
            for (String l; (l = entrada.readLine()) != null; ) {
                String r;
                try { r = atender(m, l.trim()); } catch (Exception e) { r = "NO " + e; }
                decir(r.replace('\n', ' '));
            }
        } catch (Throwable t) {
            decir("NO " + t);
        }
        System.exit(0);
    }

    private static void decir(String s) { System.out.println(s); System.out.flush(); }

    /** "e": cómo va; "a 65000": ir a ese milisegundo; "-10000": saltar esa cantidad. */
    private static String atender(MediaSessionManager m, String l) {
        MediaController x = elegir(m);
        if (x == null) return "NO hay nada que acepte saltos";
        PlaybackState e = x.getPlaybackState();
        long ahora = SystemClock.elapsedRealtime(), desde = e.getPosition();
        boolean anda = e.getState() == PlaybackState.STATE_PLAYING;
        if (anda) desde += (long) ((ahora - e.getLastPositionUpdateTime()) * e.getPlaybackSpeed());
        MediaMetadata d = x.getMetadata();
        long total = d == null ? 0 : d.getLong(MediaMetadata.METADATA_KEY_DURATION);
        if (l.equals("e")) return "OK " + x.getPackageName() + " " + desde + " " + total + " " + (anda ? 1 : 0);
        // Varios toques seguidos se suman, aunque el video todavía no haya llegado al salto anterior
        if (deQuien.equals(x.getPackageName()) && ahora - pedidoEn < 2500) desde = objetivo;
        long hasta = Math.max(0, l.startsWith("a ") ? Long.parseLong(l.substring(2)) : desde + Long.parseLong(l));
        if (total > 0) hasta = Math.min(hasta, Math.max(0, total - 2000));
        x.getTransportControls().seekTo(hasta);
        objetivo = hasta; pedidoEn = ahora; deQuien = x.getPackageName();
        return "OK " + deQuien + " " + hasta + " " + total + " " + (anda ? 1 : 0);
    }

    /** Lo que está sonando; si no suena nada, lo último que quedó en pausa. */
    private static MediaController elegir(MediaSessionManager m) {
        MediaController pausado = null;
        for (MediaController x : m.getActiveSessions(null)) {
            PlaybackState e = x.getPlaybackState();
            if (e == null || (e.getActions() & PlaybackState.ACTION_SEEK_TO) == 0) continue;
            int s = e.getState();
            if (s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING) return x;
            if (pausado == null && s == PlaybackState.STATE_PAUSED) pausado = x;
        }
        return pausado;
    }
}
