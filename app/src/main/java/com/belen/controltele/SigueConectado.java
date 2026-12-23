package com.belen.controltele;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Mientras está activo, Android no le corta la conexión a la app cuando se usa otra. */
public class SigueConectado extends Service {
    private static final String CANAL = "conexion";

    static void empezar(Context c) {
        try { c.startForegroundService(new Intent(c, SigueConectado.class)); }
        catch (RuntimeException noPermitido) { /* a lo sumo, reconecta al volver */ }
    }

    static void terminar(Context c) { c.stopService(new Intent(c, SigueConectado.class)); }

    @Override public int onStartCommand(Intent i, int marcas, int id) {
        NotificationChannel canal = new NotificationChannel(CANAL, "Conexión con la tele", NotificationManager.IMPORTANCE_MIN);
        getSystemService(NotificationManager.class).createNotificationChannel(canal);
        Notification n = new Notification.Builder(this, CANAL).setSmallIcon(R.drawable.icono_frente)
                .setContentTitle("Control Tele conectado").setContentText("Tocá para volver al control")
                .setContentIntent(PendingIntent.getActivity(this, 0,
                        new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_IMMUTABLE)).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(1, n);
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
