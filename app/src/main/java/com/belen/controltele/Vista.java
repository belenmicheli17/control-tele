package com.belen.controltele;

/** Una imagen en grises, y cómo encontrar una más chica adentro (aunque cambie el color del texto). */
class Vista {
    final int ancho, alto; final int[] g;

    Vista(int ancho, int alto, int[] argb) {
        this.ancho = ancho; this.alto = alto; g = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int c = argb[i];
            g[i] = (((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 6 + (c & 255)) / 10;
        }
    }

    /** Parecido entre -1 y 1. Se usa sin signo: el texto oscuro sobre blanco también vale. */
    double parecido(Vista m, int x, int y, int paso) {
        if (x < 0 || y < 0 || x + m.ancho > ancho || y + m.alto > alto) return 0;
        long a = 0, b = 0, aa = 0, bb = 0, ab = 0; int n = 0;
        for (int j = 0; j < m.alto; j += paso)
            for (int i = 0; i < m.ancho; i += paso) {
                int p = g[(y + j) * ancho + x + i], q = m.g[j * m.ancho + i];
                a += p; b += q; aa += p * p; bb += q * q; ab += p * q; n++;
            }
        double va = (double) n * aa - (double) a * a, vb = (double) n * bb - (double) b * b;
        if (va < 40.0 * n * n || vb <= 0) return 0;     // zona lisa: no hay nada escrito
        return Math.abs(((double) n * ab - (double) a * b) / Math.sqrt(va * vb));
    }

    /** Mejor lugar dentro del rectángulo, o null si nada llega al mínimo. */
    int[] buscar(Vista m, int x1, int y1, int x2, int y2, int paso, double minimo) {
        double mejor = 0; int bx = 0, by = 0;
        for (int y = y1; y <= y2; y++)
            for (int x = x1; x <= x2; x++) {
                double s = parecido(m, x, y, paso);
                if (s > mejor) { mejor = s; bx = x; by = y; }
            }
        return mejor > 0 && parecido(m, bx, by, 1) >= minimo ? new int[]{bx, by} : null;
    }

    /** Centro vertical de la opción resaltada (recuadro claro) del menú izquierdo de YouTube, o -1. */
    int resaltadaYouTube() {
        int inicio = -1;
        for (int y = 100; y < 1000; y++) {
            boolean claro = g[y * ancho + 60] > 200 && g[y * ancho + 440] > 200 && g[y * ancho + 462] > 200 && g[y * ancho + 20] < 80 && g[y * ancho + 490] < 120;
            if (claro && inicio < 0) inicio = y;
            if (!claro && inicio >= 0) { if (y - inicio > 40 && y - inicio < 90) return (y + inicio) / 2; inicio = -1; }
        }
        return -1;
    }

    /** Cuánto cambió la imagen debajo del menú superior, de 0 a 255 en promedio. */
    int cambio(Vista otra) {
        long suma = 0; int n = 0;
        for (int i = ancho * 170; i < g.length; i += 97) { suma += Math.abs(g[i] - otra.g[i]); n++; }
        return (int) (suma / n);
    }

    /** Si detrás del menú superior de Spotify hay un fondo liso (todas sus páginas menos Inicio). */
    boolean menuLiso() {
        int min = 255, max = 0;
        for (int y = 82; y < 150; y += 4)
            for (int x = 1300; x < 1640; x += 6) { int v = g[y * ancho + x]; min = Math.min(min, v); max = Math.max(max, v); }
        return max - min < 8;
    }

    /** Primero de arriba para abajo que llegue al mínimo, en una columna de texto. */
    int[] primero(Vista m, int x1, int x2, int y1, int y2, double minimo) {
        for (int y = y1; y <= y2; y++)
            for (int x = x1; x <= x2; x++)
                if (parecido(m, x, y, 2) >= minimo && parecido(m, x, y, 1) >= minimo) return new int[]{x, y};
        return null;
    }
}
