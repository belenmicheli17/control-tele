package com.belen.controltele;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Map;

public class MainActivity extends Activity implements ControlView.Oyente, Tele.Oyente, SigueConectado.Mando {
    private static final int DICTADO = 7;
    private static final int VERDE = 0xFF3DDC84, AMARILLO = 0xFFFFC04D, ROJO = 0xFFFF6B6B, GRIS = 0xFF8D929D;
    private static final Map<String, Integer> TECLAS = Map.of("arriba", 19, "abajo", 20, "izquierda", 21, "derecha", 22,
            "ok", 23, "atras", 4, "inicio", 3, "play", 85, "retroceder", 89, "adelantar", 90);

    private final Handler reloj = new Handler(Looper.getMainLooper());
    private ControlView control;
    private Actualizador actualizador;
    private Tele tele;
    private String app = "", cambiandoA;
    private java.util.List<String> destino = java.util.Collections.emptyList();
    private boolean visible, despierta = true, apagadaPorMi;
    private long prenderHasta, noApagarHasta;
    private volatile long ocupadaHasta;
    private int fallos, nivelVisto, maximoVisto = 15;
    private SigueConectado.Datos afuera = new SigueConectado.Datos();
    private long ignorarPausaHasta;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        control = new ControlView(this);
        control.setOyente(this);
        setContentView(control);
        actualizador = new Actualizador(this);
        SigueConectado.tomarMando(this);
        registerReceiver(pantalla, new android.content.IntentFilter(Intent.ACTION_SCREEN_ON));
    }

    // Al prender la pantalla del celu, que lo que se ve bloqueado esté al día
    private final android.content.BroadcastReceiver pantalla = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) { if (tele != null) tele.consultar(true); }
    };

    @Override protected void onResume() {
        super.onResume();
        reloj.removeCallbacksAndMessages(null);
        visible = true; fallos = 0; buscada = false; apagadaPorMi = false;
        if (tele == null) conectar(); else if (tele.lista()) SigueConectado.mostrar(this, afuera);
        reloj.post(latido);
        actualizador.buscar(false);
    }

    @Override protected void onPause() {
        super.onPause();
        visible = false;
        raton(false);
        reloj.removeCallbacks(descanso);
        reloj.postDelayed(descanso, 30 * 60000);
    }

    /** Sin la app a la vista, suelta al aparato cuando pasa media hora y no hay nada reproduciéndose. */
    private final Runnable descanso = new Runnable() {
        @Override public void run() {
            if (tele != null && afuera.reproduciendo) { reloj.postDelayed(this, 30 * 60000); return; }
            soltar();
        }
    };

    private void soltar() {
        reloj.removeCallbacksAndMessages(null);
        if (tele != null) tele.descansar();
        tele = null;
        SigueConectado.terminar(this);
    }

    private boolean activa() { return visible || SigueConectado.encendido(); }

    @Override protected void onDestroy() {
        reloj.removeCallbacksAndMessages(null);
        if (SigueConectado.mando == this) SigueConectado.mando = null;
        SigueConectado.terminar(this);
        unregisterReceiver(pantalla);
        actualizador.soltar();
        if (tele != null) tele.cerrar();
        super.onDestroy();
    }

    private final Runnable latido = new Runnable() {
        @Override public void run() {
            if (tele != null && tele.trabada()) { tele.cerrar(); fallo(tele, null); }
            boolean mirando = getSystemService(android.os.PowerManager.class).isInteractive();
            if (tele != null && mirando) tele.consultar(cambiandoA != null);
            reloj.postDelayed(this, visible ? 2000 : 5000);
        }
    };

    private String ip() { return getPreferences(MODE_PRIVATE).getString("ip", "192.168.1.254"); }

    private void conectar() {
        if (tele != null) tele.cerrar();
        control.estado(prendiendo() ? "Prendiendo…" : "Conectando…", AMARILLO);
        tele = new Tele(ip(), getFilesDir(), this);
        tele.conectar();
    }

    static int version(android.content.Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode; }
        catch (android.content.pm.PackageManager.NameNotFoundException imposible) { return 0; }
    }

    private boolean prendiendo() { return System.currentTimeMillis() < prenderHasta; }

    // ---------- lo que cuenta la tele (llega desde otros hilos) ----------

    @Override public void conectada(Tele t) {
        runOnUiThread(() -> {
            if (t != tele) return;
            fallos = 0; despierta = true; apagadaPorMi = false; buscada = false;
            control.estado("Conectado", VERDE);
            t.preparar(new java.io.File(getPackageCodePath()), version(this));
            SigueConectado.mostrar(this, afuera);
            if (prendiendo()) { prenderHasta = 0; noApagarHasta = System.currentTimeMillis() + 30000; t.prender(); }
            t.consultar(true);
        });
    }

    @Override public void fallo(Tele t, Exception e) {
        runOnUiThread(() -> {
            if (t != tele) return;
            ocupadaHasta = 0; cambiandoA = null;
            tele = null; fallos++;
            control.raton(false); app = ""; control.app(app); control.progreso(0, 0, false);
            if (apagadaPorMi && !prendiendo()) { control.estado("Apagada", GRIS); SigueConectado.terminar(this); return; }
            if (activa() && !buscada && !prendiendo() && (!t.estuvoLista() || fallos >= 3)) { buscarTele(); return; }
            if (activa() && (prendiendo() || fallos < 3)) {
                control.estado(prendiendo() ? "Prendiendo…" : "Reconectando…", AMARILLO);
                reloj.postDelayed(() -> { if (tele == null && activa()) conectar(); }, 1000);
            } else {
                prenderHasta = 0;
                control.estado(motivo + " · tocá acá", ROJO);
                sinConexionAfuera();
            }
        });
    }

    private void sinConexionAfuera() {
        if (!SigueConectado.encendido()) return;
        SigueConectado.Datos d = new SigueConectado.Datos();
        d.detalle = "Sin conexión · tocá un botón para reintentar";
        d.volumen = nivelVisto; d.maximo = maximoVisto; d.spotify = afuera.spotify;
        SigueConectado.mostrar(this, afuera = d);
    }

    private boolean buscada;
    private String motivo = "Sin conexión";

    private void buscarTele() {
        buscada = true;
        control.estado("Buscando la tele…", AMARILLO);
        String anterior = ip();
        new Thread(() -> {
            java.util.List<String> halladas = Buscador.buscar(anterior);
            runOnUiThread(() -> {
                if (tele != null || !activa()) return;
                if (halladas.isEmpty()) {
                    motivo = "No encuentro la tele";
                    control.estado(motivo + " · tocá acá", ROJO);
                    sinConexionAfuera();
                    return;
                }
                motivo = "La tele no contesta";
                if (!halladas.contains(anterior))
                    getPreferences(MODE_PRIVATE).edit().putString("ip", halladas.get(0)).apply();
                fallos = 0;
                conectar();
            });
        }).start();
    }

    @Override public void novedades(Tele t, Estado e) {
        runOnUiThread(() -> {
            if (t != tele) return;
            despierta = e.despierta;
            app = e.despierta ? e.app : "";
            control.app(app);
            control.saltos(Tele.ATRASA, Tele.ADELANTA);
            if (e.volumen >= 0) nivelVisto = e.volumen;
            if (e.maximo > 0) maximoVisto = e.maximo;
            actualizarAfuera(e);
            control.volumen(e.volumen, e.maximo);
            control.reproduciendo(Boolean.TRUE.equals(e.reproduciendo));
            if (cambiandoA != null && destino.contains(e.app)) { cambiandoA = null; ocupadaHasta = 0; }
            if (System.currentTimeMillis() < ocupadaHasta) return;
            cambiandoA = null;
            if (!e.despierta) control.estado("Apagada", GRIS);
            else control.estado(e.app.startsWith("com.stremio") ? "En Stremio" : e.app.contains("youtube") ? "En YouTube"
                    : e.app.startsWith("com.spotify") ? "En Spotify" : "Conectado", VERDE);
        });
    }

    private void actualizarAfuera(Estado e) {
        if (!e.despierta) { SigueConectado.terminar(this); return; }
        SigueConectado.Datos d = SigueConectado.Datos.de(e, nivelVisto, maximoVisto);
        if (System.currentTimeMillis() < ignorarPausaHasta) d.reproduciendo = afuera.reproduciendo;
        SigueConectado.mostrar(this, afuera = d);
    }

    /** Botones de la pantalla bloqueada, de las notificaciones y teclas de volumen del celu. */
    @Override public void desdeAfuera(String boton, int valor) {
        if (tele == null) { fallos = 0; buscada = false; conectar(); }
        SigueConectado.Datos d = afuera.copia();
        d.maximo = maximoVisto;
        switch (boton) {
            case "subir": valor = nivelVisto + 1; break;
            case "bajar": valor = nivelVisto - 1; break;
            case "volumen": break;
            default:
                if (boton.equals("play")) { d.reproduciendo = !d.reproduciendo; ignorarPausaHasta = System.currentTimeMillis() + 4000; }
                d.volumen = nivelVisto;
                SigueConectado.mostrar(this, afuera = d);
                tocar(boton);
                reloj.postDelayed(() -> { if (tele != null) tele.consultar(true); }, 4500);
                return;
        }
        valor = Math.max(0, Math.min(maximoVisto, valor));
        tele.volumen(valor, nivelVisto);
        nivelVisto = d.volumen = valor;
        control.volumen(valor, maximoVisto);
        SigueConectado.mostrar(this, afuera = d);
    }

    @Override public void progreso(Tele t, String deQuien, long posicion, long total, boolean andando) {
        runOnUiThread(() -> {
            if (t != tele) return;
            boolean corresponde = deQuien.equals(app) || andando;
            control.progreso(corresponde ? posicion : 0, corresponde ? total : 0, andando);
        });
    }

    @Override public void irA(long ms) { if (tele != null && tele.lista()) tele.irA(ms); }

    @Override public void salto(Tele t, String app, boolean adelante, int s) {
        getPreferences(MODE_PRIVATE).edit().putInt((adelante ? "adelante:" : "atras:") + app, s).apply();
    }

    @Override public void aviso(String texto) { ocupadaHasta = 0; runOnUiThread(() -> Toast.makeText(this, texto, texto.length() > 40 ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show()); }

    // ---------- lo que toca Belén ----------

    @Override public void tocar(String boton) {
        switch (boton) {
            case "apagar": vibrarCortito(); encendido(); return;
            case "apagar_corto":
                aviso(tele != null && tele.lista() && despierta ? "Mantenelo apretado para apagar todo" : "Mantenelo apretado para prender");
                return;
            case "ip": pedirIp(); return;
            case "titulo": if (tele == null) { fallos = 0; buscada = false; apagadaPorMi = false; conectar(); } return;
            case "subtitulos": case "audio": aviso("Funciona con Stremio abierto"); return;
            case "biblioteca":
                if (tele == null || !tele.lista()) return;
                control.estado("Abriendo tu biblioteca…", AMARILLO);
                ocupadaHasta = System.currentTimeMillis() + 60000;
                tele.bibliotecaSpotify(getAssets());
                return;
            case "historial":
                if (tele == null || !tele.lista()) return;
                control.estado("Abriendo el historial…", AMARILLO);
                ocupadaHasta = System.currentTimeMillis() + 60000;
                tele.historialYouTube(getAssets());
                return;
            case "teclado": if (hayTele()) pedirTexto(); return;
            case "microfono": if (hayTele()) dictar(); return;
        }
        if (!hayTele()) return;
        switch (boton) {
            case "retroceder": tele.saltar(false); break;
            case "adelantar": tele.saltar(true); break;
            case "anterior": tele.tecla(88); break;
            case "siguiente": tele.tecla(87); break;
            case "inicio": tele.inicio(); break;
            case "stremio": cambiar("Stremio", "com.stremio.one"); break;
            case "youtube": cambiar("YouTube", "com.google.android.youtube.tv", "com.google.android.youtube"); break;
            case "spotify": cambiar("Spotify", "com.spotify.tv.android", "com.spotify.music"); break;
            default: tele.tecla(TECLAS.get(boton));
        }
    }

    /** Avisa que está cambiando y no repite el pedido si se toca de nuevo mientras tanto. */
    private void cambiar(String nombre, String... paquetes) {
        if (nombre.equals(cambiandoA) && System.currentTimeMillis() < ocupadaHasta) return;
        cambiandoA = nombre; destino = java.util.Arrays.asList(paquetes);
        ocupadaHasta = System.currentTimeMillis() + 15000;
        control.estado("Cambiando a " + nombre + "…", AMARILLO);
        tele.abrirApp(nombre, paquetes);
        for (int ms : new int[]{1000, 3000}) reloj.postDelayed(() -> { if (tele != null) tele.consultar(true); }, ms);
    }

    @Override public void repetir(String boton) {
        if (tele == null || !tele.lista()) return;
        if (boton.equals("retroceder") || boton.equals("adelantar")) tele.saltar(boton.equals("adelantar"));
        else tele.repetir(TECLAS.get(boton));
    }

    @Override public void volumen(int nivel) {
        if (tele != null && tele.lista()) tele.volumen(nivel, nivelVisto);
        nivelVisto = nivel;
    }

    @Override public void idioma(boolean audio, String cual) {
        if (tele == null || !tele.lista()) return;
        control.estado(audio ? "Cambiando el audio…" : "Cambiando los subtítulos…", AMARILLO);
        ocupadaHasta = System.currentTimeMillis() + 60000;
        tele.idiomaStremio(getAssets(), audio, cual);
    }

    @Override public void raton(boolean si) {
        boolean puede = si && tele != null && tele.lista();
        if (si && !puede) aviso("Esperá a que se conecte");
        if (tele != null) tele.raton(puede);
        control.raton(puede);
    }

    @Override public void moverRaton(float dx, float dy) {
        Raton r = tele == null ? null : tele.raton();
        if (r != null) r.mover(dx, dy);
    }

    @Override public void clicRaton() {
        Raton r = tele == null ? null : tele.raton();
        if (r != null) r.clic();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (control.enRaton()) raton(false);
        else if (!control.cerrarMenu()) moveTaskToBack(true);   // sigue disponible afuera
    }

    private boolean hayTele() {
        if (tele != null) return true;      // si está conectando, queda en la cola
        fallos = 0; apagadaPorMi = false; conectar();
        return true;
    }

    private void encendido() {
        // Un segundo intento mientras está prendiendo la volvería a apagar
        if (System.currentTimeMillis() < noApagarHasta) { aviso("Está prendiendo, esperá un poquito"); return; }
        if (tele != null && tele.lista() && despierta) {
            apagadaPorMi = true; despierta = false;
            tele.apagar();
            SigueConectado.terminar(this);
            control.estado("Apagada", GRIS);
        } else {
            prenderHasta = System.currentTimeMillis() + 90000;
            noApagarHasta = System.currentTimeMillis() + 30000;
            if (tele != null && tele.lista()) { prenderHasta = 0; tele.prender(); control.estado("Prendiendo…", AMARILLO); }
            else conectar();
        }
    }

    private void vibrarCortito() {
        Vibrator v = getSystemService(Vibrator.class);
        if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE));
    }

    private void pedirTexto() {
        EditText campo = new EditText(this);
        campo.setHint("Lo que querés buscar");
        campo.setSingleLine(true);
        campo.setImeOptions(EditorInfo.IME_ACTION_SEND);
        AlertDialog d = dialogo(enYouTube() ? "Buscar en YouTube" : enSpotify() ? "Buscar en Spotify" : "Escribir en la tele", campo)
                .setPositiveButton(enYouTube() || enSpotify() ? "Buscar" : "Enviar", (x, w) -> mandarTexto(campo.getText().toString()))
                .setNeutralButton(enYouTube() || enSpotify() ? null : "Borrar lo de la tele", (x, w) -> { if (tele != null) tele.borrarTexto(); })
                .create();
        campo.setOnEditorActionListener((v, accion, ev) -> { d.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); return true; });
        mostrar(d, campo);
    }

    private boolean enYouTube() { return app.equals("com.google.android.youtube.tv"); }

    private boolean enSpotify() { return app.equals("com.spotify.tv.android"); }

    private void mandarTexto(String texto) {
        if (tele == null) return;
        if (enYouTube()) tele.buscarEnYouTube(texto); else if (enSpotify()) tele.buscarEnSpotify(texto); else tele.escribir(texto);
    }

    private void pedirIp() {
        EditText campo = new EditText(this);
        campo.setText(ip());
        campo.setSingleLine(true);
        campo.setInputType(InputType.TYPE_CLASS_PHONE);
        android.widget.Button netflix = new android.widget.Button(this);
        netflix.setText("Netflix en la tele");
        netflix.setAllCaps(false);
        android.widget.LinearLayout todo = new android.widget.LinearLayout(this);
        todo.setOrientation(android.widget.LinearLayout.VERTICAL);
        todo.addView(campo);
        todo.addView(netflix);
        AlertDialog d = dialogo("Dirección IP de la tele", todo).setPositiveButton("Guardar", (x, w) -> {
            getPreferences(MODE_PRIVATE).edit().putString("ip", campo.getText().toString().trim()).apply();
            fallos = 0; buscada = true; conectar();
        }).setNeutralButton("Buscar actualización", (x, w) -> actualizador.buscar(true)).create();
        netflix.setOnClickListener(v -> {
            d.dismiss();
            if (tele == null || !tele.lista()) { aviso("Esperá a que se conecte"); return; }
            aviso("Buscando Netflix en la tele…");
            tele.netflix(() -> runOnUiThread(this::ofrecerTienda));
        });
        d.show();
    }

    private void ofrecerTienda() {
        if (isFinishing()) return;
        new AlertDialog.Builder(this).setTitle("La Play Store está desactivada")
                .setMessage("¿La activo en la tele para buscar Netflix?")
                .setNegativeButton("No", null)
                .setPositiveButton("Activar", (x, w) -> {
                    if (tele == null || !tele.lista()) { aviso("Esperá a que se conecte"); return; }
                    aviso("Activando la tienda…");
                    tele.activarTienda();
                }).show();
    }

    private AlertDialog.Builder dialogo(String titulo, android.view.View campo) {
        FrameLayout marco = new FrameLayout(this);
        int m = Math.round(20 * getResources().getDisplayMetrics().density);
        marco.setPadding(m, m / 2, m, 0);
        marco.addView(campo);
        return new AlertDialog.Builder(this).setTitle(titulo).setView(marco).setNegativeButton("Cancelar", null);
    }

    private void mostrar(AlertDialog d, EditText campo) {
        campo.requestFocus();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        d.show();
    }

    private void dictar() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-AR")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Decí lo que querés buscar");
        try { startActivityForResult(i, DICTADO); }
        catch (ActivityNotFoundException e) { aviso("Este celu no tiene dictado por voz"); }
    }

    @Override protected void onActivityResult(int pedido, int resultado, Intent datos) {
        super.onActivityResult(pedido, resultado, datos);
        if (pedido != DICTADO || resultado != RESULT_OK || datos == null) return;
        ArrayList<String> r = datos.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (r == null || r.isEmpty()) return;
        if (tele == null) conectar();
        mandarTexto(r.get(0));
    }
}
