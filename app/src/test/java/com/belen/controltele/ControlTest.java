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

    @Test public void limpiaTexto() { assertEquals("El nino que sono 100%", Tele.limpiar("El niño que soñó 100% ")); }

    @Test public void toquesYCaptura() throws Exception {
        ControlView v = new ControlView(Robolectric.buildActivity(android.app.Activity.class).get());
        List<String> l = new ArrayList<>();
        v.setOyente(new ControlView.Oyente() {
            public void tocar(String b) { l.add(b); }
            public void repetir(String b) { }
            public void volumen(int n) { l.add("v" + n); }
        });
        int w = 720, h = 1440; float s = Math.min(w / 360f, h / ControlView.ALTO), ox = (w - 360 * s) / 2, oy = (h - ControlView.ALTO * s) / 2;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        v.estado("En Stremio", 0xFF3DDC84); v.volumen(9, 15); v.reproduciendo(true);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); v.draw(new Canvas(b));
        new java.io.File("build").mkdirs();
        try (FileOutputStream o = new FileOutputStream("build/captura.png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        float[][] puntos = {{77,112},{180,112},{283,112},{140,270},{140,186},{140,354},{56,270},{224,270},{81,427},{199,427},{180,520},{83,520},{277,520},{100,622},{308,622},{313,48},{60,45}};
        for (float[] q : puntos) { ev(v, 0, ox + q[0]*s, oy + q[1]*s); ev(v, 1, ox + q[0]*s, oy + q[1]*s); }
        assertEquals("[stremio, youtube, spotify, ok, arriba, abajo, izquierda, derecha, atras, inicio, play, retroceder, adelantar, teclado, microfono, apagar_corto, titulo]", l.toString());
        l.clear();
        ev(v, 0, ox + 310*s, oy + 300*s); ev(v, 2, ox + 310*s, oy + 700*s); ev(v, 1, ox + 310*s, oy + 700*s);
        assertEquals("[v0]", l.toString());
    }

    private void ev(View v, int a, float x, float y) {
        long t = SystemClock.uptimeMillis(); v.onTouchEvent(MotionEvent.obtain(t, t, a, x, y, 0));
    }
}
