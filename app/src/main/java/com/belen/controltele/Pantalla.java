package com.belen.controltele;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.InputStream;

/**
 * Usa los menús de Stremio y YouTube mirando la pantalla, porque no tienen un acceso directo.
 * Las imágenes de assets salen de Stremio en inglés y YouTube en español, en 1920x1080.
 */
class Pantalla {
    /** Lo que se necesita de la tele. */
    interface Manos {
        byte[] foto() throws Exception;
        void tecla(int codigo) throws Exception;
        void tocar(int x, int y) throws Exception;
        void deslizar(int x, int y1, int y2) throws Exception;
    }

    private final Manos tele;
    private final AssetManager archivos;

    Pantalla(Manos tele, AssetManager archivos) { this.tele = tele; this.archivos = archivos; }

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

    /** YouTube recién abierto en su página principal: menú izquierdo, Biblioteca (ahí está el historial). */
    String historialYouTube() throws Exception {
        Vista palabra = modelo("yt_biblioteca");
        for (int i = 0; i < 9; i++) {
            Thread.sleep(i < 2 ? 1200 : 700);
            Vista v = mirar();
            int marcada = v.resaltadaYouTube();
            int[] p = marcada < 0 ? null : v.primero(palabra, 108, 132, 120, 1000, .85);
            if (p == null) { if (i > 1) tele.tecla(21); continue; }
            int pasos = Math.round((p[1] + palabra.alto / 2f - marcada) / 78f);
            for (int k = 0; k < Math.abs(pasos); k++) { tele.tecla(pasos > 0 ? 20 : 19); Thread.sleep(180); }
            Thread.sleep(300);
            v = mirar();
            p = v.primero(palabra, 108, 132, 120, 1000, .85);
            if (p == null || Math.abs(p[1] + palabra.alto / 2 - v.resaltadaYouTube()) > 25) continue;
            tele.tecla(23);
            return null;
        }
        return "No llegué al historial. Si YouTube te pide elegir la cuenta, elegila y probá de nuevo";
    }

    /** Camino corto: si el menú de arriba ya se ve, lo toca. Devuelve si seguro que entró. */
    boolean bibliotecaDirecta() throws Exception {
        Vista palabra = modelo("sp_biblioteca"), antes = mirar();
        int[] p = antes.buscar(palabra, 900, 80, 1300, 130, 2, .85);
        if (p == null) return false;
        tele.tocar(p[0] + palabra.ancho / 2, p[1] + palabra.alto / 2);
        for (int i = 0; i < 3; i++) {
            Thread.sleep(900);
            Vista v = mirar();
            if (v.menuLiso() && v.cambio(antes) > 6) return true;
        }
        return false;
    }

    /** Spotify recién puesto en su buscador, donde el menú de arriba está siempre a la vista. */
    String bibliotecaSpotify() throws Exception {
        Vista palabra = modelo("sp_biblioteca"), antes = null; int[] p = null;
        for (int i = 0; i < 12 && p == null; i++) {
            Thread.sleep(900);
            antes = mirar();
            p = antes.buscar(palabra, 900, 80, 1300, 130, 2, .85);
        }
        if (p == null) return "No encontré Tu biblioteca. Fijate que Spotify esté abierto";
        Thread.sleep(1200);     // que terminen de cargar los resultados
        antes = mirar();
        tele.tocar(p[0] + palabra.ancho / 2, p[1] + palabra.alto / 2);
        Thread.sleep(1800);
        if (mirar().cambio(antes) > 6) return null;
        // Si no acepta toques: arriba al menú, derecha y OK
        for (int t : new int[]{19, 22, 23}) { tele.tecla(t); Thread.sleep(400); }
        Thread.sleep(1500);
        return mirar().cambio(antes) > 6 ? null : "No pude abrir Tu biblioteca";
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
