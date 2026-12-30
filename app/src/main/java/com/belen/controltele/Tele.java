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
 *
 * Los botones y las consultas van por conexiones separadas: que la tele tarde en
 * contar qué está haciendo (cargando un video, por ejemplo) no frena los botones.
 */
class Tele {
    interface Oyente {
        void conectada(Tele t);
        void fallo(Tele t, Exception e);
        void novedades(Tele t, Estado e);
        void aviso(String texto);
        void salto(Tele t, String app, boolean adelante, int segundos);
        void progreso(Tele t, String app, long posicion, long total, boolean andando);
    }

    interface Tarea { void hacer() throws Exception; }

    private final String ip;
    private final File carpeta;
    private final Oyente oyente;
    private final ExecutorService cola = Executors.newSingleThreadExecutor();
    private volatile ExecutorService sondeo = Executors.newSingleThreadExecutor();
    private final AtomicInteger pendientes = new AtomicInteger();

    private volatile Dadb principal, secundaria;
    private volatile AdbStream canal;
    private volatile Raton raton;
    private volatile boolean cerrada, lista, sondeando, moviendoVolumen;
    private volatile long venceCola, venceSondeo, proximoSondeo;
    private volatile int sondeosFallidos;
    private volatile int volumen = -1, objetivo;

    Tele(String ip, File carpeta, Oyente oyente) {
        this.ip = ip;
        this.carpeta = carpeta;
        this.oyente = oyente;
    }

    boolean lista() { return lista && !cerrada; }

    /** Si llegó a funcionar alguna vez: distingue un corte de una dirección equivocada. */
    boolean estuvoLista() { return lista; }

    boolean trabada() {
        long ahora = System.currentTimeMillis();
        if (venceSondeo > 0 && ahora > venceSondeo) soltarSondeo();
        if (venceSalto > 0 && ahora > venceSalto) { venceSalto = 0; cerrarAparte(servidor); }
        return !cerrada && ((venceCola > 0 && ahora > venceCola) || sondeosFallidos >= 4);
    }

    void conectar() {
        // El primer tiempo es largo: la tele puede estar mostrando el permiso.
        encolar(25000, () -> {
            principal = Dadb.create(ip, 5555, clave(carpeta), 4000, 0);
            venceCola = System.currentTimeMillis() + 20000;
            abrirCanal();
            lista = true;
            oyente.conectada(this);
        });
    }

    void tecla(int codigo) {
        encolar(15000, () -> apretar(codigo));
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

    // ---------- saltos: un programita nuestro que corre en la tele (ver Servidor) ----------

    static final int ATRASA = 10, ADELANTA = 30;
    private final ExecutorService aparte = Executors.newSingleThreadExecutor();
    private volatile AdbStream servidor;
    private volatile long venceSalto;

    /** Lo deja listo de fondo; la primera vez de cada versión tiene que copiarse a la tele. */
    void preparar(File apk, int version) {
        enAparte(() -> { try {
            String ruta = "/data/local/tmp/control-tele-" + version + ".apk";
            if (!principal.shell("stat -c %s " + ruta + " 2>/dev/null").getAllOutput().trim().equals("" + apk.length())) {
                principal.shell("rm -f /data/local/tmp/control-tele-*.apk");
                principal.push(apk, ruta, 0644, System.currentTimeMillis());
            }
            AdbStream s = principal.open("exec:CLASSPATH=" + ruta + " exec app_process / com.belen.controltele.Servidor 2>/dev/null");
            String r = s.getSource().readUtf8LineStrict();
            if (r.equals("LISTO")) servidor = s; else s.close();
        } finally { yaPreparado(); } });
    }

    void saltar(boolean adelante) {
        long ms = (adelante ? ADELANTA : -ATRASA) * 1000L;
        synchronized (this) {
            // Todavía se está conectando: se guarda y se hace apenas pueda
            if (!preparado) { saltoGuardado += ms; guardadoEn = System.currentTimeMillis(); return; }
        }
        enAparte(() -> { if (!pedir("" + ms)) tecla(adelante ? 90 : 89); });
    }

    private boolean preparado;
    private long saltoGuardado, guardadoEn;

    private void yaPreparado() throws Exception {
        long ms;
        synchronized (this) {
            preparado = true;
            ms = System.currentTimeMillis() - guardadoEn < 30000 ? saltoGuardado : 0;
        }
        if (ms != 0 && !pedir("" + ms)) tecla(ms > 0 ? 90 : 89);
    }

    void irA(long ms) {
        enAparte(() -> { if (!pedir("a " + ms)) oyente.aviso("No pude moverme en el video"); });
    }

    /** Manda una orden al Servidor y avisa por dónde va el video. Devuelve si la aceptó. */
    private boolean pedir(String orden) throws Exception {
        AdbStream s = servidor;
        if (s == null) return false;
        try {
            venceSalto = System.currentTimeMillis() + 6000;
            s.getSink().writeUtf8(orden + "\n").flush();
            String[] r = s.getSource().readUtf8LineStrict().split(" ");
            boolean bien = r[0].equals("OK") && r.length == 5;
            if (bien) oyente.progreso(this, r[1], Long.parseLong(r[2]), Long.parseLong(r[3]), r[4].equals("1"));
            else oyente.progreso(this, "", 0, 0, false);
            return bien;
        } catch (IOException seCorto) {
            servidor = null;
            return false;
        } finally { venceSalto = 0; }
    }

    private void enAparte(Tarea t) {
        try {
            aparte.execute(() -> { try { if (!cerrada) t.hacer(); } catch (Exception sinSaltos) { /* quedan las teclas comunes */ } });
        } catch (java.util.concurrent.RejectedExecutionException yaCerrada) { }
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

    static final String TIENDA = "am start -a android.intent.action.VIEW -p com.android.vending -d ";

    /** Si Netflix ya está, lo abre. Si no, abre su página en la tienda oficial: instalar lo decide la persona. */
    void netflix(Runnable tiendaDesactivada) {
        encolar(20000, () -> {
            String estan = paquetes("");
            for (String p : new String[]{"com.netflix.ninja", "com.netflix.mediaclient"})
                if (estan.contains("\npackage:" + p + "\n")) {
                    oyente.aviso("Netflix ya está instalado: lo abro");
                    abrirApp("Netflix", p);
                    return;
                }
            if (!estan.contains("\npackage:" + PLAY + "\n")) { oyente.aviso("La tele no tiene Play Store"); return; }
            if (paquetes("-d").contains("\npackage:" + PLAY + "\n")) { tiendaDesactivada.run(); return; }
            abrirTienda();
        });
    }

    /** Vuelve a activar la tienda y lo que ella necesita de Google, solo si estaba desactivado. */
    void activarTienda() {
        encolar(60000, () -> {
            String apagados = paquetes("-d");
            for (String p : new String[]{"com.google.android.gsf", "com.google.android.gms", PLAY})
                if (apagados.contains("\npackage:" + p + "\n")) principal.shell("pm enable " + p + " 2>&1");
            if (paquetes("-d").contains("\npackage:" + PLAY + "\n")) { oyente.aviso("La tele no me dejó activarla"); return; }
            Thread.sleep(3000);
            abrirTienda();
        });
    }

    private static final String PLAY = "com.android.vending";

    private String paquetes(String opcion) throws Exception {
        return "\n" + principal.shell("pm list packages " + opcion).getAllOutput().replace("\r", "") + "\n";
    }

    private void abrirTienda() throws Exception {
        String r = "";
        for (int i = 0; i < 3; i++) {
            r = principal.shell(TIENDA + "'market://details?id=com.netflix.ninja' 2>&1").getAllOutput();
            if (!r.contains("Error")) { oyente.aviso("Mirá la tele: se abre la tienda en Netflix"); return; }
            Thread.sleep(2000);
        }
        oyente.aviso("La tienda está activada pero no abrió: " + r.substring(r.indexOf("Error")).trim());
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
        if (raton != null) {
            raton.cerrar(); raton = null;
            encolar(15000, () -> { if (raton == null) principal.shell(Raton.LIMPIAR); });
        }
        if (encender && lista()) { raton = new Raton(); raton.abrir(principal, this::fallar); }
    }

    Raton raton() { return raton; }

    void apagar() { encolar(6000, () -> apretar(223)); }

    void prender() {
        // Queda corriendo en el aparato aunque se corte el WiFi. La tele puede tardar en
        // reaccionar, por eso se le avisa varias veces. Lo que pasó queda anotado en un archivo.
        encolar(15000, () -> principal.shell("nohup sh -c 'date; input keyevent 224; for i in 1 2 3; do sleep 3;"
                + " cmd hdmi_control onetouchplay; done; sleep 2; dumpsys power | grep mWakefulness=; dumpsys hdmi_control; date'"
                + " </dev/null >/sdcard/encendido.txt 2>&1 &"));
    }

    /** Lleva el volumen al nivel pedido de a un paso; si el pedido cambia en el camino, lo sigue. */
    void volumen(int nuevo, int actual) {
        objetivo = nuevo;
        if (moviendoVolumen) return;
        if (volumen < 0) volumen = actual;      // todavía no contestó: se mueve desde lo que se ve
        moviendoVolumen = true;
        encolar(20000, () -> {
            try {
                while (volumen != objetivo) {
                    boolean sube = objetivo > volumen;
                    apretar(sube ? 24 : 25);
                    volumen += sube ? 1 : -1;
                    venceCola = System.currentTimeMillis() + 15000;
                }
            } finally {
                moviendoVolumen = false;
            }
        });
    }

    /** Si la tele está cargada, espera más entre consulta y consulta para no sumarle trabajo. */
    void consultar(boolean ya) {
        long pedido = System.currentTimeMillis();
        if (!lista() || sondeando || moviendoVolumen || (!ya && pedido < proximoSondeo)) return;
        sondeando = true;
        venceSondeo = pedido + 20000;
        sondeo.execute(() -> {
            try {
                if (secundaria == null) secundaria = Dadb.create(ip, 5555, clave(carpeta), 4000, 0);
                Dadb d = secundaria;
                Estado e = Estado.leer(d.shell(Estado.CONSULTA).getAllOutput());
                if (d != secundaria) return;      // llegó tarde, ya se descartó
                long fin = System.currentTimeMillis();
                sondeosFallidos = 0;
                proximoSondeo = fin + Math.max(4000, (fin - pedido) * 4);
                medirSalto(e, pedido);
                if (!moviendoVolumen && e.volumen >= 0) volumen = e.volumen;
                if (!cerrada) oyente.novedades(this, e);
                enAparte(() -> pedir("e"));
                venceSondeo = 0; sondeando = false;
            } catch (Exception e) {
                if (venceSondeo > 0) soltarSondeo();
            }
        });
    }

    private synchronized void soltarSondeo() {
        if (venceSondeo == 0) return;
        Dadb vieja = secundaria;
        secundaria = null; venceSondeo = 0;
        sondeo.shutdownNow();
        sondeo = Executors.newSingleThreadExecutor();
        proximoSondeo = System.currentTimeMillis() + 10000;
        sondeosFallidos++;
        sondeando = false;
        cerrarAparte(vieja);
    }

    // Cerrar puede quedar esperando si la red se cortó: cada cosa en su hilo, nunca en la pantalla.
    private static void cerrarAparte(AutoCloseable... cosas) {
        for (AutoCloseable c : cosas)
            if (c != null) new Thread(() -> { try { c.close(); } catch (Exception ignorada) { } }).start();
    }

    /** Cierre por falta de uso: además apaga el receptor, para no ocupar memoria en la tele. */
    void descansar() {
        encolar(8000, () -> { try { principal.shell("pkill -f 'commands[.]monkey'"); } finally { cerrar(); } });
    }

    void cerrar() {
        cerrada = true;
        if (raton != null) raton.cerrar();
        cola.shutdownNow();
        sondeo.shutdownNow();
        aparte.shutdownNow();
        cerrarAparte(canal, servidor, principal, secundaria);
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
        // El receptor queda prendido en la tele entre una conexión y otra: si contesta, no hay nada que esperar.
        if (escucha(2500)) return;
        // No estaba, o quedó ocupado con una conexión muerta: se arranca de nuevo.
        // Los corchetes evitan que la orden se encuentre a sí misma.
        principal.shell("pkill -f 'commands[.]monkey'; nohup monkey --port 1080 </dev/null >/dev/null 2>&1 &");
        long hasta = System.currentTimeMillis() + 15000;
        while (System.currentTimeMillis() < hasta) {
            Thread.sleep(250);
            if (escucha(4000)) return;
        }
    }

    /** Abre el canal y comprueba que alguien conteste de verdad, sin esperar más de lo indicado. */
    private boolean escucha(int limite) {
        AdbStream c;
        try { c = principal.open("tcp:1080"); } catch (IOException nadie) { return false; }
        java.util.concurrent.atomic.AtomicBoolean listo = new java.util.concurrent.atomic.AtomicBoolean();
        Thread corte = new Thread(() -> {
            try { Thread.sleep(limite); } catch (InterruptedException contesto) { return; }
            if (listo.compareAndSet(false, true)) try { c.close(); } catch (Exception ignorada) { }
        });
        corte.start();
        try {
            c.getSink().writeUtf8("getvar build.version.sdk\n").flush();
            c.getSource().readUtf8LineStrict();
            if (listo.compareAndSet(false, true)) { canal = c; return true; }
        } catch (IOException noContesta) {
            if (listo.compareAndSet(false, true)) cerrarAparte(c);
        } finally {
            corte.interrupt();
        }
        return false;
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
