package com.belen.controltele;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dadb.AdbStream;
import dadb.Dadb;

/** Un mouse virtual: la tele lo ve como si estuviera enchufado. */
class Raton {
    private static final String REGISTRO = "{\"id\":1,\"command\":\"register\",\"name\":\"Control Tele\",\"vid\":6353,\"pid\":11520,"
            + "\"descriptor\":[5,1,9,2,161,1,9,1,161,0,5,9,25,1,41,3,21,0,37,1,149,3,117,1,129,2,149,1,117,5,129,3,"
            + "5,1,9,48,9,49,9,56,21,129,37,127,117,8,149,3,129,6,192,192]}\n";

    /** El programa del mouse no se cierra solo al cortar la conexión. */
    static final String LIMPIAR = "pkill -f 'commands[.]hid'";

    private final ExecutorService hilo = Executors.newSingleThreadExecutor();
    private volatile AdbStream canal;
    private volatile boolean cerrado;
    private float dx, dy; private boolean enCola;

    void abrir(Dadb tele, java.util.function.Consumer<Exception> siFalla) {
        hacer(() -> {
            tele.shell(LIMPIAR);
            canal = tele.open("exec:hid -");
            canal.getSink().writeUtf8(REGISTRO).flush();
        }, siFalla);
        falla = siFalla;
    }

    private java.util.function.Consumer<Exception> falla = e -> { };

    /** Junta los movimientos mientras se manda el anterior: así nunca queda atrasado. */
    synchronized void mover(float x, float y) {
        dx += x; dy += y;
        if (!enCola) { enCola = true; hacer(this::mandar, falla); }
    }

    void clic() {
        hacer(() -> { reporte(1, 0, 0); Thread.sleep(40); reporte(0, 0, 0); }, falla);
    }

    private void mandar() throws Exception {
        while (true) {
            int x, y;
            synchronized (this) {
                x = tope((int) dx); y = tope((int) dy);
                if (x == 0 && y == 0) { enCola = false; return; }
                dx -= x; dy -= y;
            }
            reporte(0, x, y);
            Thread.sleep(8);
        }
    }

    private static int tope(int v) { return Math.max(-127, Math.min(127, v)); }

    private void reporte(int boton, int x, int y) throws Exception {
        canal.getSink().writeUtf8("{\"id\":1,\"command\":\"report\",\"report\":[" + boton + "," + (x & 255) + "," + (y & 255) + ",0]}\n").flush();
    }

    private void hacer(Tele.Tarea t, java.util.function.Consumer<Exception> siFalla) {
        if (cerrado) return;
        try {
            hilo.execute(() -> {
                try { if (!cerrado) t.hacer(); }
                catch (Exception e) { if (!cerrado) siFalla.accept(e); }
            });
        } catch (java.util.concurrent.RejectedExecutionException yaCerrado) { }
    }

    void cerrar() {
        cerrado = true;
        hilo.shutdownNow();
        new Thread(() -> { try { if (canal != null) canal.close(); } catch (Exception ignorada) { } }).start();
    }
}
