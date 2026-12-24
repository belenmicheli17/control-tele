package com.belen.controltele;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lo que la tele cuenta de sí misma, leído de la salida de "dumpsys". */
class Estado {
    static final String CONSULTA =
            "dumpsys power | grep mWakefulness=;"
            + "dumpsys window displays | grep mCurrentFocus || dumpsys window | grep mCurrentFocus;"
            + "dumpsys media_session | grep -E ' package=|state=PlaybackState|metadata: *size=';"
            + "echo ENCENDIDA $(cat /proc/uptime);"
            + "dumpsys audio | grep -A 8 -e '- STREAM_MUSIC:'";

    boolean despierta = true;
    String app = "";
    String titulo = "";         // lo que se está viendo o escuchando, si la app lo cuenta
    Boolean reproduciendo;      // null: la app no lo informa
    int volumen = -1, maximo = -1;
    private long posicion = -1, actualizada, ahora = -1;
    private double velocidad;

    /** Por dónde debería ir el video en ese momento del reloj de la tele, o -1 si no se sabe. */
    long posicionEn(long reloj) {
        return posicion < 0 ? -1 : posicion + (Boolean.TRUE.equals(reproduciendo) ? (long) ((reloj - actualizada) * velocidad) : 0);
    }

    /** Segundos que saltó respecto de antes; 0 si no se puede saber. Redondea al múltiplo de 5 más cercano. */
    int salto(Estado antes) {
        if (antes == null || !app.equals(antes.app) || ahora < 0 || posicion < 0 || antes.posicion < 0) return 0;
        double s = (posicionEn(ahora) - antes.posicionEn(ahora)) / 1000.0;
        int r = (int) Math.round(s / 5) * 5;
        return Math.abs(r) <= 120 && Math.abs(s - r) <= 2 ? r : 0;
    }

    static Estado leer(String t) {
        Estado e = new Estado();
        String w = buscar(t, "mWakefulness=(\\w+)");
        e.despierta = w == null || w.equals("Awake") || w.equals("Dreaming");
        Matcher f = Pattern.compile("mCurrentFocus=\\S* ?.*?\\b([a-zA-Z][\\w]*(?:\\.\\w+)+)/").matcher(t);
        while (f.find()) e.app = f.group(1);

        String paquete = "", sonando = null;
        Boolean otra = null;
        Matcher m = Pattern.compile(" package=(\\S+)|state=PlaybackState \\{state=(?:\\w+\\()?(\\d+)\\)?(?:, position=(\\d+))?(?:.*?speed=([\\d.]+), updated=(\\d+))?").matcher(t);
        while (m.find()) {
            if (m.group(1) != null) { paquete = m.group(1); continue; }
            int s = Integer.parseInt(m.group(2));
            Boolean andando = s == 3 || s == 6 ? Boolean.TRUE : s == 2 ? Boolean.FALSE : null;
            if (andando == null) continue;
            if (paquete.equals(e.app)) {
                e.reproduciendo = andando;
                if (m.group(3) != null && m.group(5) != null) {
                    e.posicion = Long.parseLong(m.group(3)); e.velocidad = Double.parseDouble(m.group(4)); e.actualizada = Long.parseLong(m.group(5));
                }
            }
            else if (otra == null || andando) { otra = andando; sonando = paquete; }
        }
        String dueño = e.reproduciendo != null ? e.app : sonando;
        Matcher d = Pattern.compile(" package=(\\S+)|metadata: *size=\\d+, description=([^\\n]*)").matcher(t);
        for (paquete = ""; d.find(); ) {
            if (d.group(1) != null) paquete = d.group(1);
            else if (paquete.equals(dueño)) e.titulo = limpiarTitulo(d.group(2));
        }
        if (e.reproduciendo == null) e.reproduciendo = otra;

        String u = buscar(t, "ENCENDIDA (\\d+\\.\\d+)");
        if (u != null) e.ahora = (long) (Double.parseDouble(u) * 1000);

        int i = t.indexOf("- STREAM_MUSIC:");
        if (i >= 0) {
            String a = t.substring(i);
            e.maximo = numero(buscar(a, "Max: (\\d+)"));
            String v = buscar(a, "streamVolume:\\s*(\\d+)");
            if (v == null) {
                String salida = buscar(a, "Devices: (\\w+)");
                if (salida != null) v = buscar(a, "\\(" + salida + "\\): (\\d+)");
                if (v == null) v = buscar(a, "\\(default\\): (\\d+)");
            }
            e.volumen = numero(v);
            if ("true".equals(buscar(a, "Muted: (\\w+)"))) e.volumen = 0;
        }
        return e;
    }

    /** "Canción, Artista, null" -> "Canción · Artista" */
    private static String limpiarTitulo(String s) {
        java.util.LinkedHashSet<String> partes = new java.util.LinkedHashSet<>();
        for (String p : s.trim().split(", ")) if (!p.isEmpty() && !p.equals("null")) partes.add(p);
        return String.join(" · ", partes);
    }

    private static int numero(String s) { return s == null ? -1 : Integer.parseInt(s); }

    private static String buscar(String t, String p) {
        Matcher m = Pattern.compile(p).matcher(t);
        return m.find() ? m.group(1) : null;
    }
}
