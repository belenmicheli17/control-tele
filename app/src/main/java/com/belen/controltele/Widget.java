package com.belen.controltele;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.widget.RemoteViews;

import java.util.Map;

/** El control en la pantalla de inicio del celu. */
public class Widget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int id : ids) poner(c, m, id); }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) { poner(c, m, id); }

    static void actualizar(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        for (int id : m.getAppWidgetIds(new ComponentName(c, Widget.class))) poner(c, m, id);
    }

    private static void poner(Context c, AppWidgetManager m, int id) {
        RemoteViews v;
        if (Build.VERSION.SDK_INT >= 31)
            v = new RemoteViews(Map.of(new SizeF(200, 60), vista(c, R.layout.widget_bajo), new SizeF(200, 168), vista(c, R.layout.widget)));
        else
            v = vista(c, m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 200) < 168 ? R.layout.widget_bajo : R.layout.widget);
        m.updateAppWidget(id, v);
    }

    static RemoteViews vista(Context c, int diseño) {
        SigueConectado.Datos d = SigueConectado.datos;
        boolean conectado = SigueConectado.encendido();
        RemoteViews v = new RemoteViews(c.getPackageName(), diseño);
        if (diseño == R.layout.widget) {
            v.setTextViewText(R.id.titulo, conectado ? d.titulo : "Mi tele");
            v.setTextViewText(R.id.detalle, conectado ? d.detalle : "Tocá un botón para conectar");
            v.setOnClickPendingIntent(R.id.encabezado, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE));
            boton(c, v, R.id.stremio, "stremio");
            boton(c, v, R.id.youtube, "youtube");
            boton(c, v, R.id.spotify, "spotify");
        }
        v.setImageViewResource(R.id.play, conectado && d.reproduciendo ? R.drawable.widget_pausa : R.drawable.widget_play);
        v.setContentDescription(R.id.play, conectado && d.reproduciendo ? "Pausar" : "Reproducir");
        v.setImageViewResource(R.id.atras, d.spotify ? R.drawable.nota_anterior : R.drawable.nota_atrasar);
        v.setImageViewResource(R.id.adelante, d.spotify ? R.drawable.nota_siguiente : R.drawable.nota_adelantar);
        boton(c, v, R.id.play, "play");
        boton(c, v, R.id.atras, d.spotify ? "anterior" : "retroceder");
        boton(c, v, R.id.adelante, d.spotify ? "siguiente" : "adelantar");
        boton(c, v, R.id.bajar, "bajar");
        boton(c, v, R.id.subir, "subir");
        return v;
    }

    private static void boton(Context c, RemoteViews v, int id, String accion) {
        v.setOnClickPendingIntent(id, PendingIntent.getForegroundService(c, 0,
                new Intent(c, SigueConectado.class).setAction(accion), PendingIntent.FLAG_IMMUTABLE));
    }
}
