package com.belen.controltele;

import java.io.File;
import java.io.IOException;
import java.text.Normalizer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import dadb.AdbKeyPair;
import dadb.AdbStream;
import dadb.Dadb;

/**
 * Una conexión con la tele por ADB sobre WiFi. Si se traba, se descarta entera
 * con cerrar() y se crea otra: no se intenta repararla.
 */
class Tele {
    interface Oyente {
        void conectada(Tele t);
        void fallo(Tele t, Exception e);
        void novedades(Tele t, Estado e);
        void aviso(String texto);
        void salto(Tele t, String app, boolean adelante, int segundos);
    }

    interface Tarea { void hacer() throws Exception; }

    private final String ip;
    private final File carpeta;
    private final Oyente oyente;
    private final ExecutorService cola = Executors.newSingleThreadExecutor();
    private final ExecutorService sondeo = Executors.newSingleThreadExecutor();
    private final AtomicInteger pendientes = new AtomicInteger();

    private volatile Dadb principal, secundaria;
    private volatile AdbStream proceso, canal;
    private volatile Raton raton;
    private volatile boolean cerrada, lista, sondeando, moviendoVolumen;
    private volatile long venceCola, venceSondeo;
    private volatile int volumen = -1, objetivo;

    Tele(String ip, File carpeta, Oyente oyente) {
        this.ip = ip;
        this.carpeta = carpeta;
        this.oyente = oyente;
    }

    boolean lista() { return lista && !cerrada; }

    boolean trabada() {
        long ahora = System.currentTimeMillis();
        return !cerrada && ((venceCola > 0 && ahora > venceCola) || (venceSondeo > 0 && ahora > venceSondeo));
    }

    void conectar() {
        // El primer tiempo es largo: la tele puede estar mostrando el permiso.
        encolar(25000, () -> {
            principal = Dadb.create(ip, 5555, clave(carpeta), 4000, 0);
            principal.shell("echo listo");
            venceCola = System.currentTimeMillis() + 20000;
            abrirCanal();
            lista = true;
            oyente.conectada(this);
        });
    }

    void tecla(int codigo) {
        encolar(9000, () -> apretar(codigo));
        if (codigo == 89 || codigo == 90) {
            if (toques++ == 0) { base = ultimo; sentido = codigo; }
            tocadoEn = System.currentTimeMillis();
        }
    }

    // Cuánto salta cada app no figura en ningún lado: se mide con el primer toque suelto.
    private Estado ultimo, base;
    private volatile int toques, sentido;
    private volatile long tocadoEn;

    private void medirSalto(Estado e, long pedido) {
        if (toques == 0) { ultimo = e; return; }
        if (pedido - tocadoEn < 1500) return;
        int s = toques == 1 ? e.salto(base) : 0;
        if (s != 0 && (s > 0) == (sentido == 90)) oyente.salto(this, e.app, s > 0, Math.abs(s));
        toques = 0; ultimo = e;
    }

    /** Para mantener apretado: si la tele viene atrasada, no acumula toques. */
    void repetir(int codigo) { if (pendientes.get() < 2) tecla(codigo); }

    /** La tecla Inicio mandada por acá siempre abre el inicio de fábrica: se abre Projectivy directo, si está. */
    void inicio() {
        encolar(12000, () -> {
            String r = principal.shell("am start -a android.intent.action.MAIN -c android.intent.category.HOME"
                    + " -n com.spocky.projengmenu/.ui.home.MainActivity 2>&1").getAllOutput();
            if (r.contains("Error")) apretar(3);
        });
    }

    void abrirApp(String nombre, String... paquetes) {
        encolar(15000, () -> {
            for (String p : paquetes)
                for (String c : new String[]{"LEANBACK_LAUNCHER", "LAUNCHER"}) {
                    String r = principal.shell("cmd package resolve-activity --brief -a android.intent.action.MAIN"
                            + " -c android.intent.category." + c + " -p " + p + " | tail -n 1").getAllOutput().trim();
                    if (r.startsWith(p + "/")) {
                        principal.shell("am start -n '" + r + "'");
                        return;
                    }
                }
            oyente.aviso(nombre + " no está instalado en la tele");
        });
    }

    void escribir(String texto) {
        // "input text" no acepta acentos ni ñ: se mandan sin tilde.
        String limpio = limpiar(texto);
        if (limpio.isEmpty()) return;
        encolar(20000, () -> principal.shell("input text '" + limpio.replace("'", "'\\''").replace(" ", "%s") + "'"));
    }

    static String limpiar(String t) {
        return Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .replaceAll("[^\\x20-\\x7E]", "").trim();
    }

    void borrarTexto() {
        encolar(15000, () -> { for (int i = 0; i < 40; i++) apretar(67); });
    }

    /** idioma: "espanol", "ingles", "desactivado" o null para solo abrir el menú. */
    void idiomaStremio(android.content.res.AssetManager archivos, boolean audio, String idioma) {
        encolar(60000, () -> {
            String problema = pantalla(archivos).elegir(audio, idioma);
            oyente.aviso(problema != null ? problema : idioma == null ? "Elegí con las flechas y OK" : "Listo");
        });
    }

    private Pantalla pantalla(android.content.res.AssetManager archivos) {
        return new Pantalla(new Pantalla.Manos() {
            @Override public byte[] foto() throws Exception {
                try (AdbStream s = principal.open("exec:screencap -p")) { return s.getSource().readByteArray(); }
            }
            @Override public void tecla(int codigo) throws Exception { apretar(codigo); }
            @Override public void tocar(int x, int y) throws Exception {
                if (!orden("tap " + x + " " + y)) principal.shell("input tap " + x + " " + y);
            }
            @Override public void deslizar(int x, int y1, int y2) throws Exception {
                principal.shell("input swipe " + x + " " + y1 + " " + x + " " + y2 + " 500");
            }
        }, archivos);
    }

    private static final String YOUTUBE = "am start -a android.intent.action.VIEW -p com.google.android.youtube.tv -d ";

    static String direccionBusqueda(String texto) {
        return "https://www.youtube.com/results?search_query=" + codificar(texto);
    }

    void buscarEnYouTube(String texto) {
        if (!texto.trim().isEmpty()) encolar(15000, () -> principal.shell(YOUTUBE + "'" + direccionBusqueda(texto) + "'"));
    }

    private static final String SPOTIFY = "am start -a android.intent.action.VIEW -p com.spotify.tv.android -d ";

    private static String codificar(String texto) {
        try { return java.net.URLEncoder.encode(texto.trim(), "UTF-8").replace("+", "%20"); }
        catch (java.io.UnsupportedEncodingException imposible) { throw new AssertionError(imposible); }
    }

    void buscarEnSpotify(String texto) {
        if (!texto.trim().isEmpty()) encolar(15000, () -> principal.shell(SPOTIFY + "'spotify:search:" + codificar(texto) + "'"));
    }

    void bibliotecaSpotify(android.content.res.AssetManager archivos) {
        encolar(60000, () -> {
            Pantalla spotify = pantalla(archivos);
            String problema = null;
            if (!spotify.bibliotecaDirecta()) {
                principal.shell(SPOTIFY + "'spotify:search:a'");
                problema = spotify.bibliotecaSpotify();
            }
            oyente.aviso(problema != null ? problema : "Listo");
        });
    }

    void historialYouTube(android.content.res.AssetManager archivos) {
        encolar(60000, () -> {
            principal.shell(YOUTUBE + "'https://www.youtube.com/feed/history'");
            String problema = pantalla(archivos).historialYouTube();
            oyente.aviso(problema != null ? problema : "Listo");
        });
    }

    void raton(boolean encender) {
        if (raton != null) { raton.cerrar(); raton = null; }
        if (encender && lista()) { raton = new Raton(); raton.abrir(principal, this::fallar); }
    }

    Raton raton() { return raton; }

    void apagar() { encolar(6000, () -> apretar(223)); }

    void prender() {
        encolar(15000, () -> principal.shell("input keyevent 224; cmd hdmi_control onetouchplay"));
    }

    /** Lleva el volumen al nivel pedido de a un paso; si el pedido cambia en el camino, lo sigue. */
    void volumen(int nuevo) {
        objetivo = nuevo;
        if (moviendoVolumen || volumen < 0) return;
        moviendoVolumen = true;
        encolar(20000, () -> {
            try {
                for (int vuelta = 0; vuelta < 3; vuelta++) {
                    while (volumen != objetivo) {
                        boolean sube = objetivo > volumen;
                        apretar(sube ? 24 : 25);
                        volumen += sube ? 1 : -1;
                    }
                    Thread.sleep(200);
                    Estado real = Estado.leer(principal.shell(Estado.CONSULTA).getAllOutput());
                    if (real.volumen < 0 || real.volumen == objetivo) break;
                    volumen = real.volumen;
                }
            } finally {
                moviendoVolumen = false;
            }
        });
    }

    void consultar() {
        if (!lista() || sondeando || moviendoVolumen) return;
        sondeando = true;
        venceSondeo = System.currentTimeMillis() + 12000;
        long pedido = System.currentTimeMillis();
        sondeo.execute(() -> {
            try {
                if (secundaria == null) secundaria = Dadb.create(ip, 5555, clave(carpeta), 4000, 0);
                Estado e = Estado.leer(secundaria.shell(Estado.CONSULTA).getAllOutput());
                medirSalto(e, pedido);
                if (!moviendoVolumen) volumen = e.volumen;
                if (!cerrada) oyente.novedades(this, e);
            } catch (Exception e) {
                fallar(e);
            } finally {
                venceSondeo = 0;
                sondeando = false;
            }
        });
    }

    void cerrar() {
        cerrada = true;
        if (raton != null) raton.cerrar();
        cola.shutdownNow();
        sondeo.shutdownNow();
        // Cerrar puede tardar si la red se cortó: nunca en la pantalla.
        new Thread(() -> {
            for (AutoCloseable c : new AutoCloseable[]{canal, proceso, principal, secundaria})
                try { if (c != null) c.close(); } catch (Exception ignorada) { }
        }).start();
    }

    private void encolar(long limite, Tarea t) {
        if (cerrada) return;
        pendientes.incrementAndGet();
        try {
            cola.execute(() -> {
                venceCola = System.currentTimeMillis() + limite;
                try {
                    if (!cerrada) t.hacer();
                } catch (Exception e) {
                    fallar(e);
                } finally {
                    venceCola = 0;
                    pendientes.decrementAndGet();
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException yaCerrada) {
            pendientes.decrementAndGet();
        }
    }

    private void fallar(Exception e) {
        if (cerrada) return;
        cerrar();
        oyente.fallo(this, e);
    }

    // "input keyevent" arranca un programa en cada toque (tarda segundos).
    // "monkey --port" queda abierto en la tele y recibe las teclas al instante.
    private void abrirCanal() throws Exception {
        for (int i = 0; i < 20; i++) {
            try {
                canal = principal.open("tcp:1080");
                return;
            } catch (IOException todaviaNo) {
                if (i == 0) proceso = principal.open("shell:monkey --port 1080");
                Thread.sleep(500);
            }
        }
    }

    private void apretar(int codigo) throws Exception {
        if (!orden("press " + codigo)) principal.shell("input keyevent " + codigo);
    }

    private boolean orden(String texto) throws Exception {
        if (canal == null) return false;
        canal.getSink().writeUtf8(texto + "\n").flush();
        return canal.getSource().readUtf8LineStrict().startsWith("OK");
    }

    // La clave se crea una sola vez, así la tele recuerda este celu.
    private static synchronized AdbKeyPair clave(File carpeta) {
        File privada = new File(carpeta, "adbkey"), publica = new File(carpeta, "adbkey.pub");
        if (!privada.exists() || !publica.exists()) AdbKeyPair.generate(privada, publica);
        return AdbKeyPair.read(privada, publica);
    }
}
