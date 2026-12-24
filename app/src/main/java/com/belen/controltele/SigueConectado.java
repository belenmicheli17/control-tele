package com.belen.controltele;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.VolumeProvider;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;

/**
 * El control en la pantalla bloqueada y en la barra de notificaciones, como el de Spotify.
 * Mientras está, Android tampoco le corta la conexión a la app.
 */
public class SigueConectado extends Service {
    /** Lo que se muestra. */
    static class Datos {
        String titulo = "Mi tele", detalle = "Conectado";
        boolean reproduciendo, spotify;
        int volumen, maximo = 15;

        @Override public boolean equals(Object o) {
            if (!(o instanceof Datos)) return false;
            Datos d = (Datos) o;
            return titulo.equals(d.titulo) && detalle.equals(d.detalle) && reproduciendo == d.reproduciendo
                    && spotify == d.spotify && volumen == d.volumen && maximo == d.maximo;
        }
        @Override public int hashCode() { return titulo.hashCode(); }
    }

    /** Quien ejecuta los botones: la pantalla del control, aunque no esté a la vista. */
    interface Mando { void desdeAfuera(String boton, int valor); }

    static Mando mando;
    private static SigueConectado activo;
    private static Datos datos = new Datos();
    private static final String CANAL = "control";

    private MediaSession sesion;
    private VolumeProvider volumen;
    private Datos mostrado;

    static boolean encendido() { return activo != null; }

    static void mostrar(Context c, Datos d) {
        datos = d;
        if (activo != null) { activo.publicar(false); return; }
        try { c.startForegroundService(new Intent(c, SigueConectado.class)); }
        catch (RuntimeException noPermitido) { /* desde segundo plano no se puede: aparece al volver a abrir */ }
    }

    static void terminar(Context c) { c.stopService(new Intent(c, SigueConectado.class)); }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.deleteNotificationChannel("conexion");
        NotificationChannel canal = new NotificationChannel(CANAL, "Control de la tele", NotificationManager.IMPORTANCE_LOW);
        canal.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(canal);

        sesion = new MediaSession(this, "ControlTele");
        sesion.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { mandar("play"); }
            @Override public void onPause() { mandar("play"); }
            @Override public void onSkipToNext() { mandar("siguiente"); }
            @Override public void onSkipToPrevious() { mandar("anterior"); }
            @Override public void onRewind() { mandar("retroceder"); }
            @Override public void onFastForward() { mandar("adelantar"); }
            @Override public void onCustomAction(String accion, Bundle extras) { mandar(accion); }
        });
        sesion.setSessionActivity(abrir());
        activo = this;
    }

    @Override public int onStartCommand(Intent i, int marcas, int id) {
        publicar(true);
        if (i != null && i.getAction() != null) mandar(i.getAction());
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        activo = null;
        sesion.setActive(false);
        sesion.release();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    private void mandar(String boton) {
        if (mando != null) mando.desdeAfuera(boton, 0); else stopSelf();
    }

    private PendingIntent abrir() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE);
    }

    private void publicar(boolean primera) {
        Datos d = datos;
        if (!primera && d.equals(mostrado)) return;
        mostrado = d;

        // Con esto las teclas de volumen del celu mueven el de la tele
        if (volumen == null || volumen.getMaxVolume() != d.maximo) {
            volumen = new VolumeProvider(VolumeProvider.VOLUME_CONTROL_ABSOLUTE, d.maximo, d.volumen) {
                @Override public void onSetVolumeTo(int v) { if (mando != null) mando.desdeAfuera("volumen", v); }
                @Override public void onAdjustVolume(int sentido) {
                    if (sentido != 0) mandar(sentido > 0 ? "subir" : "bajar");
                }
            };
            sesion.setPlaybackToRemote(volumen);
        } else if (volumen.getCurrentVolume() != d.volumen) volumen.setCurrentVolume(d.volumen);

        sesion.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, d.titulo)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, d.detalle).build());
        sesion.setPlaybackState(estado(d));
        sesion.setActive(true);

        Notification n = notificacion(d);
        if (!primera) getSystemService(NotificationManager.class).notify(1, n);
        else if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(1, n);
    }

    // Android 13 en adelante arma los botones con esto
    private static PlaybackState estado(Datos d) {
        long acciones = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE;
        PlaybackState.Builder b = new PlaybackState.Builder();
        if (d.spotify) acciones |= PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        else b.addCustomAction("retroceder", "Retroceder", R.drawable.nota_atrasar)
                .addCustomAction("adelantar", "Adelantar", R.drawable.nota_adelantar);
        return b.addCustomAction("bajar", "Bajar volumen", R.drawable.nota_bajar)
                .addCustomAction("subir", "Subir volumen", R.drawable.nota_subir)
                .setActions(acciones)
                .setState(d.reproduciendo ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build();
    }

    // Y los Android anteriores, con esto
    private Notification notificacion(Datos d) {
        return new Notification.Builder(this, CANAL).setSmallIcon(R.drawable.icono_frente)
                .setContentTitle(d.titulo).setContentText(d.detalle).setContentIntent(abrir())
                .setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true).setShowWhen(false).setOnlyAlertOnce(true)
                .setColor(0xFF1B1D22)
                .addAction(boton("bajar", "Bajar volumen", R.drawable.nota_bajar))
                .addAction(d.spotify ? boton("anterior", "Anterior", R.drawable.nota_anterior) : boton("retroceder", "Retroceder", R.drawable.nota_atrasar))
                .addAction(d.reproduciendo ? boton("play", "Pausar", R.drawable.nota_pausa) : boton("play", "Reproducir", R.drawable.nota_play))
                .addAction(d.spotify ? boton("siguiente", "Siguiente", R.drawable.nota_siguiente) : boton("adelantar", "Adelantar", R.drawable.nota_adelantar))
                .addAction(boton("subir", "Subir volumen", R.drawable.nota_subir))
                .setStyle(new Notification.MediaStyle().setMediaSession(sesion.getSessionToken()).setShowActionsInCompactView(0, 2, 4))
                .build();
    }

    private Notification.Action boton(String accion, String nombre, int icono) {
        PendingIntent p = PendingIntent.getService(this, 0, new Intent(this, SigueConectado.class).setAction(accion), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(Icon.createWithResource(this, icono), nombre, p).build();
    }
}
