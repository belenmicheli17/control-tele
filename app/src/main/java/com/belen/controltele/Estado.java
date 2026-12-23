package com.belen.controltele;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lo que la tele cuenta de sí misma, leído de la salida de "dumpsys". */
class Estado {
    static final String CONSULTA =
            "dumpsys power | grep mWakefulness=;"
            + "dumpsys window | grep mCurrentFocus;"
            + "dumpsys media_session | grep -E ' package=|state=PlaybackState';"
            + "dumpsys audio | grep -A 8 -e '- STREAM_MUSIC:'";

    boolean despierta = true;
    String app = "";
    Boolean reproduciendo;      // null: la app no lo informa
    int volumen = -1, maximo = -1;

    static Estado leer(String t) {
        Estado e = new Estado();
        String w = buscar(t, "mWakefulness=(\\w+)");
        e.despierta = w == null || w.equals("Awake") || w.equals("Dreaming");
        Matcher f = Pattern.compile("mCurrentFocus=\\S* ?.*?\\b([a-zA-Z][\\w]*(?:\\.\\w+)+)/").matcher(t);
        while (f.find()) e.app = f.group(1);

        String paquete = "";
        Boolean otra = null;
        Matcher m = Pattern.compile(" package=(\\S+)|state=PlaybackState \\{state=(?:\\w+\\()?(\\d+)").matcher(t);
        while (m.find()) {
            if (m.group(1) != null) { paquete = m.group(1); continue; }
            int s = Integer.parseInt(m.group(2));
            Boolean andando = s == 3 || s == 6 ? Boolean.TRUE : s == 2 ? Boolean.FALSE : null;
            if (andando == null) continue;
            if (paquete.equals(e.app)) e.reproduciendo = andando;
            else if (otra == null || andando) otra = andando;
        }
        if (e.reproduciendo == null) e.reproduciendo = otra;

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

    private static int numero(String s) { return s == null ? -1 : Integer.parseInt(s); }

    private static String buscar(String t, String p) {
        Matcher m = Pattern.compile(p).matcher(t);
        return m.find() ? m.group(1) : null;
    }
}
