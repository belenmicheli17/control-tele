package com.belen.controltele;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.widget.Toast;

import java.util.List;

/** Maneja la tele desde el widget o las notificaciones cuando la pantalla del control está cerrada. */
class Suelto implements SigueConectado.Mando, Tele.Oyente {
    private static final int DESCANSO = 30 * 60000;
    private final Context c;
    private final Handler reloj = new Handler(Looper.getMainLooper());
    private final SharedPreferences guardado;
    private SigueConectado.Datos datos;
    private Tele tele;
    private String pendiente;
    private int nivel, maximo = 15, fallos, valorPendiente;
    private boolean buscada, cerrado;
    private long pedidoEn, ignorarPausaHasta;

    Suelto(Context c, SigueConectado.Datos ultimos) {
        this.c = c;
        guardado = c.getSharedPreferences("MainActivity", Context.MODE_PRIVATE);
        datos = ultimos;
        nivel = ultimos.volumen; maximo = ultimos.maximo;
        reloj.post(latido);
        reloj.postDelayed(descanso, DESCANSO);
    }

    void cerrar() {
        cerrado = true;
        reloj.removeCallbacksAndMessages(null);
        if (tele != null) tele.cerrar();
        tele = null;
    }

    private final Runnable latido = new Runnable() {
        @Override public void run() {
            if (tele != null && tele.trabada()) { Tele t = tele; t.cerrar(); fallo(t, null); }
            if (tele != null && c.getSystemService(PowerManager.class).isInteractive()) tele.consultar(false);
            reloj.postDelayed(this, 4000);
        }
    };

    private final Runnable descanso = new Runnable() {
        @Override public void run() {
            if (tele != null && datos.reproduciendo) { reloj.postDelayed(this, DESCANSO); return; }
            if (tele != null) { tele.descansar(); tele = null; }
            SigueConectado.terminar(c);
        }
    };

    private String ip() { return guardado.getString("ip", "192.168.1.254"); }

    private void conectar() {
        mostrar("Conectando…");
        tele = new Tele(ip(), c.getFilesDir(), this);
        tele.conectar();
    }

    private void mostrar(String detalle) {
        SigueConectado.Datos d = datos.copia();
        d.detalle = detalle;
        SigueConectado.mostrar(c, datos = d);
    }

    @Override public void desdeAfuera(String boton, int valor) {
        reloj.removeCallbacks(descanso);
        reloj.postDelayed(descanso, DESCANSO);
        pedidoEn = System.currentTimeMillis();
        if (tele == null) { fallos = 0; buscada = false; conectar(); }
        hacer(boton, valor);
    }

    private void hacer(String boton, int valor) {
        if (!tele.lista()) { pendiente = boton; valorPendiente = valor; }
        SigueConectado.Datos d = datos.copia();
        switch (boton) {
            case "bajar": case "subir": case "volumen":
                int v = boton.equals("volumen") ? valor : nivel + (boton.equals("subir") ? 1 : -1);
                v = Math.max(0, Math.min(maximo, v));
                tele.volumen(v, nivel);
                nivel = d.volumen = v;
                break;
            case "stremio": d.detalle = "Abriendo Stremio…"; tele.abrirApp("Stremio", "com.stremio.one"); break;
            case "youtube": d.detalle = "Abriendo YouTube…"; tele.abrirApp("YouTube", "com.google.android.youtube.tv", "com.google.android.youtube"); break;
            case "spotify": d.detalle = "Abriendo Spotify…"; tele.abrirApp("Spotify", "com.spotify.tv.android", "com.spotify.music"); break;
            case "retroceder": tele.saltar(false); break;
            case "adelantar": tele.saltar(true); break;
            case "anterior": tele.tecla(88); break;
            case "siguiente": tele.tecla(87); break;
            case "play":
                tele.tecla(85);
                d.reproduciendo = !d.reproduciendo;
                ignorarPausaHasta = System.currentTimeMillis() + 4000;
                break;
            default: return;
        }
        SigueConectado.mostrar(c, datos = d);
        for (int ms : new int[]{1500, 4500}) reloj.postDelayed(() -> { if (tele != null) tele.consultar(true); }, ms);
    }

    @Override public void conectada(Tele t) {
        reloj.post(() -> {
            if (t != tele || cerrado) return;
            fallos = 0; buscada = false; pendiente = null;
            t.preparar(new java.io.File(c.getPackageCodePath()), MainActivity.version(c));
            t.consultar(true);
        });
    }

    @Override public void fallo(Tele t, Exception e) {
        reloj.post(() -> {
            if (t != tele || cerrado) return;
            tele = null; fallos++;
            if (!t.estuvoLista() && !buscada) {
                buscada = true;
                mostrar("Buscando la tele…");
                String anterior = ip();
                new Thread(() -> {
                    List<String> halladas = Buscador.buscar(anterior);
                    reloj.post(() -> {
                        if (cerrado || tele != null) return;
                        if (halladas.isEmpty()) { pendiente = null; mostrar("No encuentro la tele"); return; }
                        if (!halladas.contains(anterior)) guardado.edit().putString("ip", halladas.get(0)).apply();
                        reintentar();
                    });
                }).start();
            } else if (fallos < 3) reintentar();
            else { pendiente = null; mostrar("Sin conexión · tocá para reintentar"); }
        });
    }

    /** Si el botón se perdió con el corte, se repite; salvo que ya haya pasado mucho. */
    private void reintentar() {
        conectar();
        if (pendiente != null && System.currentTimeMillis() - pedidoEn < 30000) hacer(pendiente, valorPendiente);
        else pendiente = null;
    }

    @Override public void novedades(Tele t, Estado e) {
        reloj.post(() -> {
            if (t != tele || cerrado) return;
            if (!e.despierta) { mostrar("La tele está apagada"); return; }
            if (e.volumen >= 0) nivel = e.volumen;
            if (e.maximo > 0) maximo = e.maximo;
            SigueConectado.Datos d = SigueConectado.Datos.de(e, nivel, maximo);
            if (System.currentTimeMillis() < ignorarPausaHasta) d.reproduciendo = datos.reproduciendo;
            SigueConectado.mostrar(c, datos = d);
        });
    }

    @Override public void progreso(Tele t, String app, long posicion, long total, boolean andando) { }

    @Override public void aviso(String texto) { reloj.post(() -> Toast.makeText(c, texto, Toast.LENGTH_SHORT).show()); }

    @Override public void salto(Tele t, String app, boolean adelante, int s) {
        guardado.edit().putInt((adelante ? "adelante:" : "atras:") + app, s).apply();
    }
}
