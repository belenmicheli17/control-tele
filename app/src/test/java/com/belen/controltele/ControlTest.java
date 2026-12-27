package com.belen.controltele;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ControlTest {
    private static final String TELE = "  mWakefulness=Awake\n"
            + "  mCurrentFocus=Window{a1b2 u0 com.stremio.one/com.stremio.tv.MainActivity}\n"
            + "      package=com.spotify.tv.android\n      state=PlaybackState {state=2, position=0}\n"
            + "      package=com.stremio.one\n      state=PlaybackState {state=3, position=10, buffered position=0}\n"
            + "- STREAM_MUSIC:\n   Muted: false\n   Min: 0\n   Max: 15\n"
            + "   Current: 2 (speaker): 11, 400 (hdmi): 9, 40000000 (default): 5\n   Devices: hdmi\n";

    @Test public void leeEstado() {
        Estado e = Estado.leer(TELE);
        assertTrue(e.despierta); assertEquals("com.stremio.one", e.app);
        assertEquals(Boolean.TRUE, e.reproduciendo); assertEquals(9, e.volumen); assertEquals(15, e.maximo);
        assertEquals(4, Estado.leer(TELE.replace("   Current", "   streamVolume:4\n   Current")).volumen);
        assertEquals(0, Estado.leer(TELE.replace("Muted: false", "Muted: true")).volumen);
        assertFalse(Estado.leer(TELE.replace("Awake", "Asleep")).despierta);
        assertEquals(-1, Estado.leer("").volumen);
    }

    @Test public void leeTitulo() {
        String t = TELE.replace("state=3, position=10, buffered position=0}\n", "state=3, position=10, buffered position=0}\n      metadata: size=8, description=Capítulo 3, Una serie, null\n");
        assertEquals("Capítulo 3 · Una serie", Estado.leer(t).titulo);
        assertEquals("", Estado.leer(TELE).titulo);
    }

    @Test public void notificacion() {
        List<String> l = new ArrayList<>();
        SigueConectado.mando = (b, v) -> l.add(b + v);
        SigueConectado s = Robolectric.setupService(SigueConectado.class);
        s.onStartCommand(null, 0, 1);
        SigueConectado.Datos d = new SigueConectado.Datos(); d.titulo = "Una canción"; d.spotify = true; d.reproduciendo = true; d.volumen = 4; d.maximo = 30;
        SigueConectado.mostrar(s, d);
        android.app.Notification n = org.robolectric.Shadows.shadowOf((android.app.Service) s).getLastForegroundNotification();
        assertEquals(5, n.actions.length);
        android.app.Notification u = org.robolectric.Shadows.shadowOf(s.getSystemService(android.app.NotificationManager.class)).getNotification(1);
        assertEquals("Una canción", u.extras.getString("android.title")); assertEquals("Pausar", u.actions[2].title);
        s.onStartCommand(new android.content.Intent().setAction("subir"), 0, 2);
        assertEquals("[subir0]", l.toString());
        s.onDestroy();
    }

    @Test public void widget() throws Exception {
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
        c.getResources().getDisplayMetrics().density = 2; c.getResources().getDisplayMetrics().scaledDensity = 2; c.getResources().getDisplayMetrics().densityDpi = 320;
        Bitmap b = Bitmap.createBitmap(760, 660, Bitmap.Config.ARGB_8888); Canvas lienzo = new Canvas(b); lienzo.drawColor(0xFF5B7A99);
        int y = 20;
        for (int[] q : new int[][]{{R.layout.widget, 400}, {R.layout.widget_bajo, 180}}) {
            View v = Widget.vista(c, q[0]).apply(c, new android.widget.FrameLayout(c));
            v.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(q[1], View.MeasureSpec.EXACTLY));
            v.layout(0, 0, 720, q[1]);
            lienzo.save(); lienzo.translate(20, y); v.draw(lienzo); lienzo.restore(); y += q[1] + 30;
        }
        try (FileOutputStream o = new FileOutputStream("build/widget.png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    @Test public void limpiaTexto() { assertEquals("El nino que sono 100%", Tele.limpiar("El niño que soñó 100% ")); }

    @Test public void toquesYCaptura() throws Exception {
        ControlView v = new ControlView(Robolectric.buildActivity(android.app.Activity.class).get());
        List<String> l = new ArrayList<>();
        v.setOyente(new ControlView.Oyente() {
            public void tocar(String b) { l.add(b); }
            public void repetir(String b) { l.add(b); }
            public void volumen(int n) { l.add("v" + n); }
            public void idioma(boolean a, String c) { l.add(a + ":" + c); }
            public void raton(boolean si) { l.add("raton" + si); }
            public void moverRaton(float x, float y) { l.add("mover"); }
            public void clicRaton() { l.add("clic"); }
            public void irA(long ms) { l.add("ir" + ms / 60000); }
        });
        int w = 720, h = 1520; float s = Math.min(w / 360f, h / ControlView.ALTO), ox = (w - 360 * s) / 2, oy = (h - ControlView.ALTO * s) / 2;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        v.estado("En Stremio", 0xFF3DDC84); v.volumen(9, 15); v.reproduciendo(true); v.app("com.stremio.one"); v.saltos(10, 30); v.progreso(1325000, 6000000, true);
        Bitmap b = Bitmap.createBitmap(w * 3, h, Bitmap.Config.ARGB_8888); Canvas lienzo = new Canvas(b);
        dibujar(v, lienzo, 0);
        tocar(v, 95, 629, s, ox, oy); dibujar(v, lienzo, w);
        tocar(v, 180, 540, s, ox, oy);
        v.app("com.spotify.tv.android"); dibujar(v, lienzo, w); tocar(v, 180, 629, s, ox, oy); tocar(v, 83, 520, s, ox, oy); tocar(v, 277, 520, s, ox, oy); v.app("com.stremio.one");
        v.raton(true); dibujar(v, lienzo, w * 2);
        tocar(v, 140, 270, s, ox, oy);
        dosDedos(v, 60, 500, 180, 0, s, ox, oy); dosDedos(v, 60, 500, 0, -90, s, ox, oy);
        tocar(v, 66, 666, s, ox, oy); tocar(v, 144, 666, s, ox, oy); tocar(v, 222, 666, s, ox, oy); v.raton(false);
        assertEquals("[false:ingles, biblioteca, anterior, siguiente, clic, izquierda, izquierda, izquierda, izquierda, izquierda, abajo, abajo, atras, inicio, ratonfalse]", l.toString()); l.clear();
        new java.io.File("build").mkdirs();
        try (FileOutputStream o = new FileOutputStream("build/captura.png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        v.app("com.google.android.youtube.tv"); tocar(v, 180, 629, s, ox, oy);
        tocar(v, 180, 586, s, ox, oy);
        assertEquals("[historial, ir50]", l.toString()); l.clear();
        assertEquals("https://www.youtube.com/results?search_query=el%20ni%C3%B1o%20%27so%C3%B1%C3%B3%27".replace("%27", "%27"), Tele.direccionBusqueda("el niño 'soñó'"));
        float[][] puntos = {{77,112},{180,112},{283,112},{140,270},{140,186},{140,354},{56,270},{224,270},{62,427},{140,427},{218,427},{180,520},{83,520},{277,520},{100,691},{308,691},{313,48},{60,45}};
        for (float[] q : puntos) { ev(v, 0, ox + q[0]*s, oy + q[1]*s); ev(v, 1, ox + q[0]*s, oy + q[1]*s); }
        assertEquals("[stremio, youtube, spotify, ok, arriba, abajo, izquierda, derecha, atras, inicio, ratontrue, play, retroceder, adelantar, teclado, microfono, apagar_corto, titulo]", l.toString());
        l.clear();
        ev(v, 0, ox + 310*s, oy + 300*s); ev(v, 2, ox + 310*s, oy + 700*s); ev(v, 1, ox + 310*s, oy + 700*s);
        assertEquals("[v0]", l.toString());
    }

    private void dosDedos(View v, float x, float y, float dx, float dy, float s, float ox, float oy) {
        long t = SystemClock.uptimeMillis();
        for (int i = -1; i <= 11; i++) {
            float a = Math.max(0, Math.min(10, i)) / 10f;
            int n = i < 0 || i > 10 ? 1 : 2, acc = i < 0 ? 0 : i == 0 ? 5 | (1 << 8) : i == 11 ? 1 : 2;
            MotionEvent.PointerProperties[] pp = new MotionEvent.PointerProperties[n]; MotionEvent.PointerCoords[] pc = new MotionEvent.PointerCoords[n];
            for (int k = 0; k < n; k++) {
                pp[k] = new MotionEvent.PointerProperties(); pp[k].id = k; pc[k] = new MotionEvent.PointerCoords();
                pc[k].x = ox + (x + dx * a + k * 20) * s; pc[k].y = oy + (y + dy * a) * s;
            }
            v.onTouchEvent(MotionEvent.obtain(t, t, acc, n, pp, pc, 0, 0, 1, 1, 0, 0, 0, 0));
        }
    }

    @Test public void mideSaltos() {
        String b = "mCurrentFocus=Window{a u0 com.stremio.one/x.Y}\n      package=com.stremio.one\n      state=PlaybackState {state=%d, position=%d, buffered position=0, speed=1.0, updated=%d, actions=7}\nENCENDIDA %s 9.9\n";
        Estado a = Estado.leer(String.format(b, 3, 60000, 100000, "101.00"));
        assertEquals(30, Estado.leer(String.format(b, 3, 94000, 104000, "104.50")).salto(a));
        assertEquals(-10, Estado.leer(String.format(b, 3, 53000, 104000, "104.50")).salto(a));
        assertEquals(0, Estado.leer(String.format(b, 3, 60000, 100000, "104.50")).salto(a));
        Estado q = Estado.leer(String.format(b, 2, 60000, 100000, "101.00"));
        assertEquals(15, Estado.leer(String.format(b, 2, 75000, 104000, "104.50")).salto(q));
    }

    private void dibujar(View v, Canvas c, int x) { c.save(); c.translate(x, 0); c.clipRect(0, 0, v.getWidth(), v.getHeight()); v.draw(c); c.restore(); }

    private void tocar(View v, float x, float y, float s, float ox, float oy) { ev(v, 0, ox + x*s, oy + y*s); ev(v, 1, ox + x*s, oy + y*s); }

    private void ev(View v, int a, float x, float y) {
        long t = SystemClock.uptimeMillis(); v.onTouchEvent(MotionEvent.obtain(t, t, a, x, y, 0));
    }
}
