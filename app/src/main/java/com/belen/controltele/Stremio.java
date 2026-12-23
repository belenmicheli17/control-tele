package com.belen.controltele;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.InputStream;

/**
 * Elige subtítulos y audio en el reproductor de Stremio mirando la pantalla:
 * Stremio no acepta teclas directas y no siempre deja leer sus menús.
 * Las imágenes de assets salen de la app en inglés, en 1920x1080.
 */
class Stremio {
    /** Lo que se necesita de la tele. */
    interface Manos {
        byte[] foto() throws Exception;
        void tecla(int codigo) throws Exception;
        void tocar(int x, int y) throws Exception;
        void deslizar(int x, int y1, int y2) throws Exception;
    }

    private final Manos tele;
    private final AssetManager archivos;

    Stremio(Manos tele, AssetManager archivos) { this.tele = tele; this.archivos = archivos; }

    /** Devuelve null si salió bien, o el mensaje para mostrar. */
    String elegir(boolean audio, String idioma) throws Exception {
        Vista titulo = modelo(audio ? "titulo_audio" : "titulo_subtitulos");
        Vista icono = modelo(audio ? "icono_audio" : "icono_subtitulos");

        // 1. Mostrar la barra y tocar el ícono
        int[] boton = null;
        for (int i = 0; i < 3 && boton == null; i++) {
            tele.tecla(20);
            Thread.sleep(500);
            boton = mirar().buscar(icono, 60, 950, 1700, 1000, 2, .8);
        }
        if (boton == null) return "Primero poné una serie o película en Stremio";
        tele.tocar(boton[0] + icono.ancho / 2, boton[1] + icono.alto / 2);

        // 2. Esperar el menú
        Vista v = null; int[] t = null;
        for (int i = 0; i < 4 && t == null; i++) {
            Thread.sleep(600);
            v = mirar();
            t = v.buscar(titulo, 250, 100, 900, 800, 4, .8);
        }
        if (t == null) return "No se abrió el menú. Probá de nuevo";
        if (idioma == null) return null;    // "Elegir en la tele"

        // 3. Buscar el idioma, bajando por la lista si hace falta
        Vista palabra = modelo(idioma);
        int[] p = null;
        for (int i = 0; i < 6; i++) {
            p = v.primero(palabra, t[0] + 22, t[0] + 38, t[1] + 50, 945, .85);
            if (p != null || audio) break;
            tele.deslizar(t[0] + 150, 820, 420);
            Thread.sleep(500);
            v = mirar();
        }
        if (p != null) {
            tele.tocar(p[0] + palabra.ancho / 2, p[1] + palabra.alto / 2);
            Thread.sleep(800);
        }
        tele.tecla(4);  // cierra el menú: ya comprobamos que está abierto
        if (p != null) return null;
        return "Acá no hay " + (audio ? "audio" : "subtítulos") + " en " + (idioma.equals("ingles") ? "inglés" : "español");
    }

    private Vista mirar() throws Exception {
        byte[] b = tele.foto();
        Bitmap m = BitmapFactory.decodeByteArray(b, 0, b.length);
        if (m == null) throw new java.io.IOException("captura vacía");
        if (m.getWidth() != 1920) m = Bitmap.createScaledBitmap(m, 1920, 1080, true);
        return vista(m);
    }

    private Vista modelo(String nombre) throws Exception {
        try (InputStream in = archivos.open(nombre + ".png")) { return vista(BitmapFactory.decodeStream(in)); }
    }

    private static Vista vista(Bitmap m) {
        int[] p = new int[m.getWidth() * m.getHeight()];
        m.getPixels(p, 0, m.getWidth(), 0, 0, m.getWidth(), m.getHeight());
        return new Vista(m.getWidth(), m.getHeight(), p);
    }
}
