package com.belen.controltele;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Mira si hay una versión nueva en GitHub y la instala encima de la actual. */
class Actualizador {
    private static final String BASE = "https://github.com/belenmicheli17/control-tele/releases/";
    private static final String AVISO = "com.belen.controltele.INSTALACION";
    private final Activity a;
    private boolean preguntado;

    private final BroadcastReceiver resultado = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirmar = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirmar != null) a.startActivity(confirmar);
            } else if (s != PackageInstaller.STATUS_SUCCESS && s != PackageInstaller.STATUS_FAILURE_ABORTED) {
                avisar("No se pudo actualizar");
            }
        }
    };

    Actualizador(Activity a) {
        this.a = a;
        IntentFilter f = new IntentFilter(AVISO);
        if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(resultado, f, Context.RECEIVER_NOT_EXPORTED);
        else a.registerReceiver(resultado, f);
    }

    void soltar() { a.unregisterReceiver(resultado); }

    void buscar(boolean aPedido) {
        if (aPedido) preguntado = false;
        if (preguntado) return;
        new Thread(() -> {
            try {
                // La página "latest" redirige a .../tag/v45. No se usa la API de GitHub porque limita las
                // consultas por conexión, y en Starlink muchas casas comparten la misma.
                HttpURLConnection c = (HttpURLConnection) new URL(BASE + "latest").openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(10000); c.setReadTimeout(20000);
                String destino = c.getHeaderField("Location");
                c.disconnect();
                int nueva = Integer.parseInt(destino.substring(destino.lastIndexOf('/') + 1).replaceAll("\\D", ""));
                if (nueva > MainActivity.version(a)) preguntar(BASE + "download/v" + nueva + "/ControlTele.apk");
                else if (aPedido) avisar("Ya tenés la última versión");
            } catch (Exception sinInternet) {
                if (aPedido) avisar("No pude buscar la actualización. Probá en un rato");
            }
        }).start();
    }

    private void preguntar(String url) {
        a.runOnUiThread(() -> {
            if (a.isFinishing() || preguntado) return;
            preguntado = true;
            new AlertDialog.Builder(a).setTitle("Hay una versión nueva")
                    .setMessage("Se instala encima, no perdés nada.")
                    .setPositiveButton("Actualizar", (d, w) -> instalar(url))
                    .setNegativeButton("Después", null).show();
        });
    }

    private void instalar(String url) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            avisar("Activá el permiso, volvé y tocá Actualizar");
            preguntado = false;
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            return;
        }
        avisar("Descargando…");
        new Thread(() -> {
            try {
                byte[] apk = bajar(url);
                PackageInstaller pi = a.getPackageManager().getPackageInstaller();
                int id = pi.createSession(new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL));
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (OutputStream o = s.openWrite("app", 0, apk.length)) { o.write(apk); s.fsync(o); }
                    int marcas = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getBroadcast(a, id, new Intent(AVISO).setPackage(a.getPackageName()), marcas).getIntentSender());
                }
            } catch (Exception e) {
                avisar("No se pudo descargar la actualización");
            }
        }).start();
    }

    private void avisar(String t) { a.runOnUiThread(() -> Toast.makeText(a, t, Toast.LENGTH_LONG).show()); }

    private static byte[] bajar(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(20000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        } finally { c.disconnect(); }
    }
}
