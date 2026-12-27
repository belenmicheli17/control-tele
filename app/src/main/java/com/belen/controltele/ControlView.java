package com.belen.controltele;

import android.content.Context;
import android.graphics.*;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.graphics.PathParser;

import java.util.ArrayList;
import java.util.List;

/** Todo el control, dibujado en una grilla de 360 x ALTO que se escala a la pantalla. */
public class ControlView extends View {
    public interface Oyente {
        void tocar(String boton);
        void repetir(String boton);
        void volumen(int nivel);
        void idioma(boolean audio, String cual);
        void raton(boolean encendido);
        void moverRaton(float dx, float dy);
        void clicRaton();
        void irA(long ms);
    }

    static final float ANCHO = 360, ALTO = 738;
    private static final int BLANCO = 0xFFFFFFFF, NEGRO = 0xFF15161A;
    private static final float TRAZO = 2.4f;
    private static final float VX = 284, VAN = 52;
    private float vy() { return raton ? 20 : 158; }
    private float val() { return raton ? 686 : 294; }

    private static class Zona {
        final String id; final Path forma; final Region region = new Region();
        Zona(String id, Path forma) {
            this.id = id; this.forma = forma;
            // x10 para que el toque tenga precisión fina
            Path p = new Path(forma); Matrix m = new Matrix(); m.setScale(10, 10); p.transform(m);
            region.setPath(p, new Region(0, 0, 3600, 7600));
        }
        boolean contiene(float x, float y) { return region.contains((int) (x * 10), (int) (y * 10)); }
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Zona> zonas = new ArrayList<>();
    private final Path cruz, media;
    private final Typeface media500 = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private Oyente oyente;

    private String titulo = "Mi tele", detalle = "Conectando…";
    private int punto = 0xFFFFC04D;
    private boolean reproduciendo;
    private int volumen = 0, maximo = 15;
    private long ignorarPlay, ignorarVolumen;

    private Zona apretada;
    private boolean arrastrando, largoHecho;
    private float yInicial, nivelInicial, nivelVivo, avanceApagado;
    private long bajoEn;
    private float escala = 1, ox, oy;

    public ControlView(Context c) {
        super(c);
        setContentDescription("Control remoto de la tele");
        cruz = organica(140, 270, 57, 36, 77, 22, true);
        media = organica(180, 520, 47, 25, 97, 30, false);

        zona("apagar", circulo(313, 48, 27));
        zona("titulo", rect(20, 18, 220, 60, 10));
        zona("stremio", rect(24, 88, 104, 48, 0));
        zona("youtube", rect(128, 88, 104, 48, 0));
        zona("spotify", rect(232, 88, 104, 48, 0));
        zona("ok", circulo(140, 270, 42));
        // Triángulos desde el centro: toda la cruz responde, no solo la flechita
        zona("arriba", pathDe("M140 270L52 158H228Z"));
        zona("abajo", pathDe("M140 270L52 382H228Z"));
        zona("izquierda", pathDe("M140 270L28 182V358Z"));
        zona("derecha", pathDe("M140 270L252 182V358Z"));
        zona("atras", rect(28, 402, 68, 50, 25));
        zona("inicio", rect(106, 402, 68, 50, 25));
        zona("raton", rect(184, 402, 68, 50, 25));
        zona("especial", rect(24, 606, 312, 46, 24));
        zona("subtitulos", rect(24, 606, 151, 46, 24));
        zona("audio", rect(185, 606, 151, 46, 24));
        zona("play", circulo(180, 520, 42));
        zona("retroceder", circulo(83, 520, 32));
        zona("adelantar", circulo(277, 520, 32));
        zona("microfono", circulo(308, 691, 27));
        zona("teclado", rect(24, 664, 312, 54, 28));
    }

    void setOyente(Oyente o) { oyente = o; }

    void estado(String detalle, int color) { this.detalle = detalle; punto = color; invalidate(); }

    void reproduciendo(boolean si) {
        if (System.currentTimeMillis() < ignorarPlay || si == reproduciendo) return;
        reproduciendo = si; invalidate();
    }

    void volumen(int v, int max) {
        if (arrastrando || System.currentTimeMillis() < ignorarVolumen || v < 0 || max < 1) return;
        volumen = v; maximo = max; invalidate();
    }

    // ---------- formas ----------

    /**
     * Un círculo central (radio R) unido a círculos chicos (radio r, a distancia d)
     * con curvas de radio f que tocan a los dos: por eso la unión se ve continua.
     */
    static Path organica(float cx, float cy, float R, float r, float d, float f, boolean cuatro) {
        double x = ((R + f) * (R + f) - (r + f) * (r + f) + d * d) / (2 * d);
        double y = Math.sqrt((R + f) * (R + f) - x * x);
        float grande = (float) Math.toDegrees(Math.atan2(y, x));
        float chico = (float) Math.toDegrees(Math.atan2(y, d - x));
        Path t = new Path();
        int brazos = cuatro ? 4 : 2; float paso = 360f / brazos;
        for (int i = 0; i < brazos; i++) {
            float g = i * paso;
            // curva de entrada, punta redonda, curva de salida y arco central hasta el brazo siguiente
            arco(t, cx, cy, g, x, -y, f, 180 - grande, -(180 - grande - chico), i == 0);
            arco(t, cx, cy, g, d, 0, r, -(180 - chico), 2 * (180 - chico), false);
            arco(t, cx, cy, g, x, y, f, -chico, -(180 - grande - chico), false);
            arco(t, cx, cy, g, 0, 0, R, grande, paso - 2 * grande, false);
        }
        t.close();
        return t;
    }

    private static void arco(Path t, float cx, float cy, float giro, double x, double y, float r,
                             float desde, float barrido, boolean nuevo) {
        double a = Math.toRadians(giro);
        float px = (float) (cx + x * Math.cos(a) - y * Math.sin(a));
        float py = (float) (cy + x * Math.sin(a) + y * Math.cos(a));
        t.arcTo(new RectF(px - r, py - r, px + r, py + r), desde + giro, barrido, nuevo);
    }

    private static Path circulo(float x, float y, float r) { Path t = new Path(); t.addCircle(x, y, r, Path.Direction.CW); return t; }
    private static Path rect(float x, float y, float w, float h, float r) { Path t = new Path(); t.addRoundRect(x, y, x + w, y + h, r, r, Path.Direction.CW); return t; }
    private static Path pathDe(String d) { return PathParser.createPathFromPathData(d); }
    private void zona(String id, Path t) { zonas.add(new Zona(id, t)); }
    private boolean esta(String id) { return apretada != null && apretada.id.equals(id); }

    // ---------- dibujo ----------

    @Override
    protected void onSizeChanged(int w, int h, int a, int b) {
        escala = Math.min(w / ANCHO, h / ALTO);
        ox = (w - ANCHO * escala) / 2; oy = (h - ALTO * escala) / 2;
    }

    @Override
    protected void onDraw(Canvas c) {
        p.reset(); p.setAntiAlias(true);
        p.setShader(new LinearGradient(0, 0, 0, getHeight(), 0xFF1B1D22, 0xFF0D0E11, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, getWidth(), getHeight(), p);
        c.translate(ox, oy); c.scale(escala, escala);
        if (raton) { pantallaRaton(c); return; }

        texto(c, titulo, 28, 43, 20, BLANCO, Paint.Align.LEFT, media500);
        lleno(c, circulo(32, 60, 4), punto);
        texto(c, detalle, 43, 65, 14, 0xFFDADDE3, Paint.Align.LEFT, Typeface.DEFAULT);

        sombra(c, circulo(313, 48, 23), 0xFFE23B41, 0xFFD2343A, 4, 5);
        if (esta("apagar")) lleno(c, circulo(313, 48, 23), 0x26FFFFFF);
        icono(c, 313, 48, 1, "M12 3.5v8M7 6.8a7.5 7.5 0 1 0 10 0", BLANCO);
        if (avanceApagado > 0) {
            trazo(BLANCO, 3);
            c.drawArc(new RectF(285, 20, 341, 76), -90, 360 * avanceApagado, false, p);
        }

        c.save(); c.clipPath(rect(24, 88, 312, 48, 24));
        app(c, "stremio", 24, 0xFF7450E6); app(c, "youtube", 128.5f, 0xFFE0313D); app(c, "spotify", 233, 0xFF159A4B);
        c.restore();
        texto(c, "Stremio", 77, 117.5f, 16, BLANCO, Paint.Align.CENTER, media500);
        texto(c, "YouTube", 180, 117.5f, 16, BLANCO, Paint.Align.CENTER, media500);
        texto(c, "Spotify", 283, 117.5f, 16, BLANCO, Paint.Align.CENTER, media500);

        tecla(c, cruz, 157, 383);
        luz(c, "arriba", 140, 193); luz(c, "abajo", 140, 347); luz(c, "izquierda", 63, 270); luz(c, "derecha", 217, 270);
        flecha(c, 140, 186, -90); flecha(c, 140, 354, 90); flecha(c, 56, 270, 180); flecha(c, 224, 270, 0);
        blanca(c, 140, 270, 41, esta("ok"));
        texto(c, "OK", 140, 278, 23, NEGRO, Paint.Align.CENTER, Typeface.DEFAULT_BOLD);

        pildora(c, "atras", 28, 402, 68, 50); pildora(c, "inicio", 106, 402, 68, 50);
        pildora(c, "raton", 184, 402, 68, 50);
        icono(c, 218, 427, 1.05f, RATON, BLANCO);
        icono(c, 62, 427, 1.05f, VOLVER, BLANCO);
        icono(c, 140, 427, 1.05f, CASA, BLANCO);

        barraVolumen(c);

        tecla(c, media, 473, 567);
        if (esta("retroceder")) lleno(c, circulo(83, 520, 25), 0x22FFFFFF);
        if (esta("adelantar")) lleno(c, circulo(277, 520, 25), 0x22FFFFFF);
        if (enSpotify) { cancion(c, 83, 520, -1); cancion(c, 277, 520, 1); }
        else { doble(c, 82, 520, -1); doble(c, 278, 520, 1); }
        if (enSpotify) {
            texto(c, "Mantené: " + (atrasa.isEmpty() ? "atrás" : atrasa), 78, 561, 12, 0xFFDADDE3, Paint.Align.CENTER, media500);
            texto(c, "Mantené: " + (adelanta.isEmpty() ? "adelante" : adelanta), 282, 561, 12, 0xFFDADDE3, Paint.Align.CENTER, media500);
        } else {
            texto(c, atrasa, 83, 561, 13, 0xFFDADDE3, Paint.Align.CENTER, media500);
            texto(c, adelanta, 277, 561, 13, 0xFFDADDE3, Paint.Align.CENTER, media500);
        }
        blanca(c, 180, 520, 37, esta("play"));
        trazo(NEGRO, reproduciendo ? 7.5f : 6);
        if (reproduciendo) { c.drawLine(172, 509.5f, 172, 530.5f, p); c.drawLine(188, 509.5f, 188, 530.5f, p); }
        else { p.setStyle(Paint.Style.FILL_AND_STROKE); c.drawPath(pathDe("M174.5 509.5L191.5 520L174.5 530.5Z"), p); }

        if (enSpotify) {
            pildora(c, "especial", 24, 606, 312, 46);
            icono(c, 118, 629, .95f, "M5 4v16M10 4v16M14.5 5l4.5 15", BLANCO);
            texto(c, "Tu biblioteca", 140, 634.5f, 16, BLANCO, Paint.Align.LEFT, media500);
        } else if (enYouTube) {
            pildora(c, "especial", 24, 606, 312, 46);
            icono(c, 134, 629, .95f, "M12 4a8 8 0 1 1-7.4 5M4.500 4.500V9H9M12 8v4.500l3 2", BLANCO);
            texto(c, "Historial", 156, 634.5f, 16, BLANCO, Paint.Align.LEFT, media500);
        } else {
        int capa = enStremio ? -1 : c.saveLayerAlpha(0, 596, ANCHO, 664, 90);
        pildora(c, "subtitulos", 24, 606, 151, 46); pildora(c, "audio", 185, 606, 151, 46);
        icono(c, 59, 629, .95f, "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2zM7 12h3M13.5 12H17M7 15.5h6M16 15.5h1", BLANCO);
        texto(c, "Subtítulos", 79, 634.5f, 16, BLANCO, Paint.Align.LEFT, media500);
        icono(c, 234, 629, .95f, "M4 10v4M8 7v10M12 4v16M16 8v8M20 10.5v3", BLANCO);
        texto(c, "Audio", 254, 634.5f, 16, BLANCO, Paint.Align.LEFT, media500);
        if (capa >= 0) c.restoreToCount(capa);
        }

        pildora(c, "teclado", 24, 664, 312, 54);
        icono(c, 56, 691, 1.05f, "M4 6h16a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM6.5 10h.01M10 10h.01M14 10h.01M17.5 10h.01M8 14h8", BLANCO);
        texto(c, enYouTube ? "Buscar en YouTube" : enSpotify ? "Buscar en Spotify" : "Escribir o dictar", 82, 696.5f, 16, BLANCO, Paint.Align.LEFT, media500);
        blanca(c, 308, 691, 21, esta("microfono"));
        icono(c, 308, 691, .95f, "M12 3.5a3 3 0 0 1 3 3V11a3 3 0 0 1-6 0V6.5a3 3 0 0 1 3-3zM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21", NEGRO);
        barraAvance(c);
        if (menu != null) menu(c);
    }

    private static final String VOLVER = "M8.5 5L4 9.5l4.5 4.5M4 9.5h10.5a5 5 0 0 1 0 10H10";
    private static final String CASA = "M4 11l8-7 8 7v8.5h-5.5V14h-5v5.5H4z";
    private static final String FLECHAS = "M12 3v18M3 12h18M9 6l3-3 3 3M9 18l3 3 3-3M6 9l-3 3 3 3M18 9l3 3-3 3";

    private void pantallaRaton(Canvas c) {
        Path t = rect(20, 20, 248, 686, 40);
        tecla(c, t, 20, 706);
        if (dedos > 0) lleno(c, t, 0x10FFFFFF);
        icono(c, 144, 268, 1.9f, RATON, BLANCO);
        texto(c, "Mové el dedo", 144, 326, 18, BLANCO, Paint.Align.CENTER, media500);
        texto(c, "Un toque hace clic", 144, 352, 15, 0xFFDADDE3, Paint.Align.CENTER, Typeface.DEFAULT);
        texto(c, "Con dos dedos te desplazás", 144, 375, 15, 0xFFDADDE3, Paint.Align.CENTER, Typeface.DEFAULT);
        trazo(0x1FFFFFFF, 1); c.drawLine(44, 626, 244, 626, p);
        for (int i = 0; i < 3; i++) {
            Path b = rect(32 + i * 78, 640, 68, 52, 26);
            boolean dedo = botonPad == i;
            if (i == 2) sombra(c, b, dedo ? 0xFFE3E5EA : BLANCO, dedo ? 0xFFC6CAD2 : 0xFFD9DCE2, 3, 5);
            else { sombra(c, b, 0xFF4A4F5A, 0xFF383C45, 3, 5); if (dedo) lleno(c, b, 0x22FFFFFF); }
            icono(c, 66 + i * 78, 666, 1.05f, i == 0 ? VOLVER : i == 1 ? CASA : FLECHAS, i == 2 ? NEGRO : BLANCO);
        }
        barraVolumen(c);
    }

    // ---------- barra de avance ----------

    private static final float AX = 74, AAN = 212, AY = 586;
    private long posicion, total, medidaEn, ignorarAvance;
    private boolean andando, buscando;
    private float dedoEn;

    /** total 0: no hay nada que mostrar. */
    void progreso(long pos, long tot, boolean anda) {
        if (buscando || (System.currentTimeMillis() < ignorarAvance && tot > 0)) return;
        posicion = pos; total = tot; andando = anda; medidaEn = System.currentTimeMillis();
        invalidate();
    }

    private long vaPor() {
        if (buscando) return (long) (dedoEn * total);
        return Math.min(total, posicion + (andando ? System.currentTimeMillis() - medidaEn : 0));
    }

    static String reloj(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private void barraAvance(Canvas c) {
        if (total <= 0) return;
        long va = vaPor(); float x = AX + AAN * va / total;
        texto(c, reloj(va), 24, AY + 4.5f, 13, buscando ? BLANCO : 0xFFDADDE3, Paint.Align.LEFT, media500);
        texto(c, reloj(total), 336, AY + 4.5f, 13, 0xFFDADDE3, Paint.Align.RIGHT, media500);
        lleno(c, rect(AX, AY - 2.5f, AAN, 5, 2.5f), 0xFF3A3E47);
        lleno(c, rect(AX, AY - 2.5f, Math.max(5, x - AX), 5, 2.5f), BLANCO);
        blanca(c, x, AY, buscando ? 10 : 7.5f, false);
        if (andando && !buscando) postInvalidateDelayed(1000);
    }

    private void toqueAvance(MotionEvent e, float x) {
        dedoEn = Math.max(0, Math.min(1, (x - AX) / AAN));
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { buscando = true; vibrar(); }
        else if (a == MotionEvent.ACTION_UP) {
            long ms = vaPor();
            buscando = false; posicion = ms; medidaEn = System.currentTimeMillis(); ignorarAvance = medidaEn + 4000;
            vibrar(); oyente.irA(ms);
        } else if (a == MotionEvent.ACTION_CANCEL) buscando = false;
        invalidate();
    }

    // ---------- menú de idiomas ----------

    private static final String[][] SUBTITULOS = {{"Español", "espanol"}, {"Inglés", "ingles"}, {"Sin subtítulos", "desactivado"}, {"Elegir en la tele", null}};
    private static final String[][] AUDIO = {{"Español", "espanol"}, {"Inglés", "ingles"}, {"Elegir en la tele", null}};
    private String menu; private int opcion = -1;

    private String[][] opciones() { return menu.equals("audio") ? AUDIO : SUBTITULOS; }
    private float arribaMenu() { return ALTO - 90 - opciones().length * 62; }
    private int opcionEn(float x, float y) {
        int i = (int) Math.floor((y - arribaMenu() - 66) / 62);
        return x > 24 && x < 336 && i >= 0 && i < opciones().length ? i : -1;
    }

    private void menu(Canvas c) {
        lleno(c, rect(-200, -200, 760, 1200, 0), 0xB8000000);
        float y = arribaMenu();
        sombra(c, rect(0, y, 360, 500, 34), 0xFF23262C, 0xFF1A1C21, -4, 14);
        texto(c, menu.equals("audio") ? "Audio" : "Subtítulos", 28, y + 42, 20, BLANCO, Paint.Align.LEFT, media500);
        for (int i = 0; i < opciones().length; i++) {
            Path t = rect(24, y + 66 + i * 62, 312, 52, 26);
            if (opcion == i) sombra(c, t, BLANCO, 0xFFD9DCE2, 4, 6); else tecla(c, t, y + 66 + i * 62, y + 118 + i * 62);
            texto(c, opciones()[i][0], 180, y + 98 + i * 62, 17, opcion == i ? NEGRO : BLANCO, Paint.Align.CENTER, media500);
        }
    }

    private boolean toqueMenu(MotionEvent e, float x, float y) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_CANCEL) opcion = -1;
        else if (a != MotionEvent.ACTION_UP) opcion = opcionEn(x, y);
        else {
            int i = opcionEn(x, y);
            if (i >= 0 || y < arribaMenu()) {
                boolean audio = menu.equals("audio"); String[][] o = opciones();
                menu = null; opcion = -1;
                if (i >= 0) { vibrar(); oyente.idioma(audio, o[i][1]); }
            }
        }
        invalidate();
        return true;
    }

    boolean cerrarMenu() { if (menu == null) return false; menu = null; invalidate(); return true; }

    // ---------- pad del mouse ----------

    private static final String RATON = "M12 3a6 6 0 0 1 6 6v6a6 6 0 0 1-12 0V9a6 6 0 0 1 6-6zM12 7v3";
    private boolean raton, enStremio, enYouTube, enSpotify; private int dedos, maxDedos; private float ux, uy, recorrido;

    void raton(boolean si) { raton = si; dedos = 0; enPad = false; botonPad = -1; invalidate(); }
    boolean enRaton() { return raton; }

    private String atrasa = "", adelanta = "";
    void saltos(int a, int b) {
        String x = a > 0 ? "\u2212" + a + " s" : "", y = b > 0 ? "+" + b + " s" : "";
        if (!x.equals(atrasa) || !y.equals(adelanta)) { atrasa = x; adelanta = y; invalidate(); }
    }
    void app(String nombre) {
        boolean s = nombre.startsWith("com.stremio"), y = nombre.equals("com.google.android.youtube.tv"), p = nombre.equals("com.spotify.tv.android");
        if (s == enStremio && y == enYouTube && p == enSpotify) return;
        enStremio = s; enYouTube = y; enSpotify = p; if (!s) menu = null; invalidate();
    }

    /** Dos dedos: cada tramo manda una flecha. En la tele es lo único que desplaza en todas las apps. */
    private void toquePad(MotionEvent e, float x, float y) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                maxDedos = 1; recorrido = restoX = restoY = 0; eje = 0; bajoEn = System.currentTimeMillis();
            case MotionEvent.ACTION_POINTER_DOWN:
                dedos = e.getPointerCount(); maxDedos = Math.max(maxDedos, dedos); ux = x; uy = y; break;
            case MotionEvent.ACTION_POINTER_UP: dedos = e.getPointerCount() - 1; ux = Float.NaN; break;
            case MotionEvent.ACTION_MOVE:
                if (Float.isNaN(ux)) { ux = x; uy = y; break; }
                float dx = x - ux, dy = y - uy; ux = x; uy = y;
                recorrido += Math.abs(dx) + Math.abs(dy);
                if (maxDedos == 1) { if (recorrido > 4) oyente.moverRaton(dx * 2.4f, dy * 2.4f); break; }
                restoX += dx; restoY += dy;
                if (eje == 0 && Math.max(Math.abs(restoX), Math.abs(restoY)) > 12)
                    eje = Math.abs(restoX) > Math.abs(restoY) ? 1 : 2;
                // El contenido sigue a los dedos: arrastrar hacia arriba baja, hacia la izquierda avanza
                while (eje == 1 && Math.abs(restoX) >= 34) { boolean izq = restoX < 0; restoX += izq ? 34 : -34; paso(izq ? "derecha" : "izquierda"); }
                while (eje == 2 && Math.abs(restoY) >= 34) { boolean sube = restoY < 0; restoY += sube ? 34 : -34; paso(sube ? "abajo" : "arriba"); }
                break;
            case MotionEvent.ACTION_UP:
                if (maxDedos == 1 && recorrido < 8 && System.currentTimeMillis() - bajoEn < 300) { vibrar(); oyente.clicRaton(); }
            case MotionEvent.ACTION_CANCEL: dedos = 0; enPad = false;
        }
        invalidate();
    }
    private void paso(String flecha) { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); oyente.repetir(flecha); }
    private float restoX, restoY; private int eje, botonPad = -1;
    private static int botonEn(float x, float y) { return y < 630 || y > 706 || x < 27 || x > 261 ? -1 : (int) ((x - 27) / 78); }
    private boolean enPad;

    private void barraVolumen(Canvas c) {
        float vy = vy(), val = val();
        Path marco = rect(VX, vy, VAN, val, 26);
        tecla(c, marco, vy, vy + val);
        float nivel = (arrastrando ? nivelVivo : volumen) / (float) maximo;
        c.save(); c.clipPath(marco);
        p.reset(); p.setAntiAlias(true);
        p.setShader(new LinearGradient(0, vy, 0, vy + val, BLANCO, 0xFFD9DCE2, Shader.TileMode.CLAMP));
        c.drawRect(VX, vy + val * (1 - nivel), VX + VAN, vy + val, p);
        c.restore();
        boolean mudo = nivel <= 0.001f;
        icono(c, 310, vy + val - 26, 1, mudo ? "M4 9.5h3.5L12 6v12l-4.5-3.5H4zM16 9.5l5 5M21 9.5l-5 5"
                : "M4 9.5h3.5L12 6v12l-4.5-3.5H4zM15.5 9.5a3.5 3.5 0 0 1 0 5M18 7a7 7 0 0 1 0 10",
                val * nivel > 38 ? NEGRO : BLANCO);
    }

    private void tecla(Canvas c, Path t, float y1, float y2) {
        sombra(c, t, 0xFF3A3E47, 0xFF262930, 6, 8);
        trazo(0, 1); p.setColor(BLANCO);
        p.setShader(new LinearGradient(0, y1, 0, y2, new int[]{0xFF656A76, 0xFF3A3E47, 0xFF22252B}, new float[]{0, .4f, 1}, Shader.TileMode.CLAMP));
        c.drawPath(t, p);
    }

    private void sombra(Canvas c, Path t, int arriba, int abajo, float dy, float radio) {
        RectF b = new RectF(); t.computeBounds(b, true);
        p.reset(); p.setAntiAlias(true);
        p.setColor(0x80000000);
        p.setMaskFilter(new BlurMaskFilter(radio, BlurMaskFilter.Blur.NORMAL));
        c.save(); c.translate(0, dy); c.drawPath(t, p); c.restore();
        p.setMaskFilter(null); p.setColor(BLANCO);
        p.setShader(new LinearGradient(0, b.top, 0, b.bottom, arriba, abajo, Shader.TileMode.CLAMP));
        c.drawPath(t, p);
    }

    private void blanca(Canvas c, float x, float y, float r, boolean apretado) {
        sombra(c, circulo(x, y, apretado ? r * .95f : r), apretado ? 0xFFE3E5EA : BLANCO, apretado ? 0xFFC6CAD2 : 0xFFD9DCE2, 4, 6);
    }

    private void pildora(Canvas c, String id, float x, float y, float w, float h) {
        Path t = rect(x, y, w, h, h / 2);
        tecla(c, t, y, y + h);
        if (esta(id)) lleno(c, t, 0x22FFFFFF);
    }

    private void app(Canvas c, String id, float x, int color) {
        lleno(c, rect(x, 88, 103, 48, 0), color);
        if (esta(id)) lleno(c, rect(x, 88, 103, 48, 0), 0x33FFFFFF);
    }

    private void luz(Canvas c, String id, float x, float y) { if (esta(id)) lleno(c, circulo(x, y, 36), 0x22FFFFFF); }

    private void lleno(Canvas c, Path t, int color) { p.reset(); p.setAntiAlias(true); p.setColor(color); c.drawPath(t, p); }

    private void trazo(int color, float ancho) {
        p.reset(); p.setAntiAlias(true); p.setColor(color); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(ancho);
        p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
    }

    private void icono(Canvas c, float x, float y, float s, String d, int color) {
        c.save(); c.translate(x - 12 * s, y - 12 * s); c.scale(s, s);
        trazo(color, TRAZO / s); c.drawPath(pathDe(d), p); c.restore();
    }

    private void flecha(Canvas c, float x, float y, float giro) {
        c.save(); c.translate(x, y); c.rotate(giro);
        trazo(BLANCO, 4); p.setStyle(Paint.Style.FILL_AND_STROKE);
        c.drawPath(pathDe("M-4.5 -6L5.5 0L-4.5 6Z"), p); c.restore();
    }

    private void cancion(Canvas c, float x, float y, float lado) {
        c.save(); c.translate(x, y); c.scale(lado, 1);
        trazo(BLANCO, 3); c.drawLine(8, -6.5f, 8, 6.5f, p);
        p.setStyle(Paint.Style.FILL_AND_STROKE);
        c.drawPath(pathDe("M-7 -6L3 0L-7 6Z"), p); c.restore();
    }

    private void doble(Canvas c, float x, float y, float lado) {
        c.save(); c.translate(x, y); c.scale(lado, 1);
        trazo(BLANCO, 3); p.setStyle(Paint.Style.FILL_AND_STROKE);
        c.drawPath(pathDe("M1.5 -5.5L9 0L1.5 5.5ZM-8.5 -5.5L-1 0L-8.5 5.5Z"), p); c.restore();
    }

    private void texto(Canvas c, String t, float x, float y, float tam, int color, Paint.Align al, Typeface f) {
        p.reset(); p.setAntiAlias(true); p.setSubpixelText(true);
        p.setColor(color); p.setTextSize(tam); p.setTextAlign(al); p.setTypeface(f);
        c.drawText(t, x, y, p);
    }

    // ---------- toque ----------

    private final Runnable repetidor = new Runnable() {
        @Override public void run() {
            if (apretada == null) return;
            oyente.repetir(apretada.id);
            boolean salto = apretada.id.equals("retroceder") || apretada.id.equals("adelantar");
            postDelayed(this, salto ? 700 : 130);
        }
    };

    // En Spotify: un toque cambia de canción, mantener mueve segundos (para los podcasts)
    private final Runnable segundos = new Runnable() {
        @Override public void run() {
            if (apretada == null) return;
            largoHecho = true; vibrar();
            oyente.tocar(apretada.id);
            postDelayed(this, 800);
        }
    };

    private final Runnable mantener = new Runnable() {
        @Override public void run() {
            if (apretada == null) return;
            float a = (System.currentTimeMillis() - bajoEn) / 1000f;
            if (a >= 1) {
                largoHecho = true; avanceApagado = 0;
                oyente.tocar("apagar");
            } else {
                avanceApagado = a; postOnAnimation(this);
            }
            invalidate();
        }
    };

    private final Runnable largoTitulo = () -> { largoHecho = true; oyente.tocar("ip"); };

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = (e.getX() - ox) / escala, y = (e.getY() - oy) / escala;
        if (menu != null) return toqueMenu(e, x, y);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN)
            enPad = raton && x < 274 && y < 630;
        if (enPad) { toquePad(e, x, y); return true; }
        if (raton && !arrastrando && (botonPad >= 0 || (e.getActionMasked() == MotionEvent.ACTION_DOWN && botonEn(x, y) >= 0))) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) botonPad = botonEn(x, y);
            else if (a == MotionEvent.ACTION_UP) {
                int b = botonPad == botonEn(x, y) ? botonPad : -1;
                botonPad = -1;
                if (b >= 0) vibrar();
                if (b == 0) oyente.tocar("atras"); else if (b == 1) oyente.tocar("inicio"); else if (b == 2) oyente.raton(false);
            } else if (a == MotionEvent.ACTION_CANCEL) botonPad = -1;
            invalidate();
            return true;
        }
        if (buscando || (!raton && total > 0 && e.getActionMasked() == MotionEvent.ACTION_DOWN
                && y > AY - 14 && y < AY + 16 && x > AX - 14 && x < AX + AAN + 14)) { toqueAvance(e, x); return true; }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (x >= VX - 10 && y >= vy() - 6 && y <= vy() + val() + 6) {
                    arrastrando = true; yInicial = y; nivelInicial = nivelVivo = volumen;
                    vibrar(); return true;
                }
                apretada = null;
                if (raton) return false;
                for (Zona z : zonas) if (z.contiene(x, y) && (enYouTube || enSpotify || !z.id.equals("especial"))) { apretada = z; break; }
                if (apretada == null) return false;
                bajoEn = System.currentTimeMillis(); largoHecho = false;
                switch (apretada.id) {
                    case "apagar": postOnAnimation(mantener); break;
                    case "titulo": postDelayed(largoTitulo, 700); break;
                    case "teclado": case "microfono": case "subtitulos": case "audio": case "especial": break;
                    case "arriba": case "abajo": case "izquierda": case "derecha":
                    case "retroceder": case "adelantar":
                        if (enSpotify) { postDelayed(segundos, 500); break; }
                        // fallthrough: estas además se repiten al mantener
                        postDelayed(repetidor, 420);
                    default:
                        vibrar(); disparar(apretada.id);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (arrastrando) {
                    // Se mueve desde el nivel actual: apoyar el dedo nunca da un salto de volumen
                    nivelVivo = Math.max(0, Math.min(maximo, nivelInicial + (yInicial - y) / val() * maximo));
                    int v = Math.round(nivelVivo);
                    if (v != volumen) { volumen = v; if (v == 0 || v == maximo) vibrar(); oyente.volumen(v); }
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (apretada != null && !largoHecho && apretada.contiene(x, y)
                        && java.util.Arrays.asList("teclado", "microfono", "titulo", "subtitulos", "audio", "especial").contains(apretada.id)) {
                    vibrar(); disparar(apretada.id);
                } else if (enSpotify && !largoHecho && apretada != null && (apretada.id.equals("retroceder") || apretada.id.equals("adelantar"))) {
                    vibrar(); oyente.tocar(apretada.id.equals("adelantar") ? "siguiente" : "anterior");
                } else if (apretada != null && apretada.id.equals("apagar") && !largoHecho) {
                    oyente.tocar("apagar_corto");
                }
                // sigue
            case MotionEvent.ACTION_CANCEL:
                if (arrastrando) ignorarVolumen = System.currentTimeMillis() + 3000;
                arrastrando = false; apretada = null; avanceApagado = 0;
                removeCallbacks(repetidor); removeCallbacks(mantener); removeCallbacks(largoTitulo); removeCallbacks(segundos);
                invalidate();
                return true;
        }
        return true;
    }

    private void disparar(String id) {
        if (id.equals("play")) { reproduciendo = !reproduciendo; ignorarPlay = System.currentTimeMillis() + 3000; }
        if (enStremio && (id.equals("subtitulos") || id.equals("audio"))) { menu = id; invalidate(); return; }
        if (id.equals("raton")) { oyente.raton(true); return; }
        oyente.tocar(id.equals("especial") ? enSpotify ? "biblioteca" : "historial" : id);
    }

    private void vibrar() { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }
}
