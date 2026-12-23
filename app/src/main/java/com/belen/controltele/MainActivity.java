package com.belen.controltele;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dadb.AdbKeyPair;
import dadb.Dadb;

/** Control de prueba: izquierda, OK y derecha, por ADB sobre WiFi. */
public class MainActivity extends Activity {
    // Un solo hilo: los botones llegan a la tele en el orden en que se apretaron.
    private final ExecutorService red = Executors.newSingleThreadExecutor();
    private Dadb tele;
    private String ipConectada;
    private EditText ip;
    private TextView estado;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout pantalla = new LinearLayout(this);
        pantalla.setOrientation(LinearLayout.VERTICAL);
        pantalla.setGravity(Gravity.CENTER);
        pantalla.setBackgroundColor(Color.parseColor("#15171C"));
        pantalla.setPadding(dp(24), dp(24), dp(24), dp(24));

        ip = new EditText(this);
        ip.setText(getPreferences(MODE_PRIVATE).getString("ip", "192.168.1.254"));
        ip.setTextColor(Color.WHITE);
        ip.setGravity(Gravity.CENTER);
        ip.setSingleLine(true);
        pantalla.addView(ip);

        estado = new TextView(this);
        estado.setText("Apretá un botón para conectar");
        estado.setTextColor(Color.LTGRAY);
        estado.setGravity(Gravity.CENTER);
        estado.setPadding(0, dp(12), 0, dp(48));
        pantalla.addView(estado);

        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER);
        fila.addView(boton("◀", 21));   // izquierda
        fila.addView(boton("OK", 23));
        fila.addView(boton("▶", 22));   // derecha
        pantalla.addView(fila);

        setContentView(pantalla);
    }

    private Button boton(String texto, final int tecla) {
        Button boton = new Button(this);
        boton.setText(texto);
        boton.setTextSize(24);
        boton.setTextColor(Color.WHITE);
        GradientDrawable fondo = new GradientDrawable();
        fondo.setShape(GradientDrawable.OVAL);
        fondo.setColor(Color.parseColor(tecla == 23 ? "#4C6EF5" : "#2A2E37"));
        boton.setBackground(fondo);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(92), dp(92));
        p.setMargins(dp(8), 0, dp(8), 0);
        boton.setLayoutParams(p);
        boton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                enviar(tecla);
            }
        });
        return boton;
    }

    private void enviar(final int tecla) {
        final String destino = ip.getText().toString().trim();
        getPreferences(MODE_PRIVATE).edit().putString("ip", destino).apply();
        red.execute(() -> {
            try {
                if (tele == null || !destino.equals(ipConectada)) {
                    cerrar();
                    mostrar("Conectando… si la tele pide permiso, aceptalo");
                    tele = Dadb.create(destino, 5555, clave());
                    ipConectada = destino;
                }
                tele.shell("input keyevent " + tecla);
                mostrar("Conectado");
            } catch (Exception e) {
                cerrar();
                mostrar("No se pudo: " + e.getMessage());
            }
        });
    }

    // La clave se crea una sola vez, así la tele recuerda este celu.
    private AdbKeyPair clave() throws Exception {
        File privada = new File(getFilesDir(), "adbkey");
        File publica = new File(getFilesDir(), "adbkey.pub");
        if (!privada.exists() || !publica.exists()) AdbKeyPair.generate(privada, publica);
        return AdbKeyPair.read(privada, publica);
    }

    private void cerrar() {
        try {
            if (tele != null) tele.close();
        } catch (Exception ignorada) {
        }
        tele = null;
    }

    private void mostrar(final String texto) {
        runOnUiThread(() -> estado.setText(texto));
    }

    private int dp(int valor) {
        return Math.round(valor * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        red.execute(this::cerrar);
        red.shutdown();
        super.onDestroy();
    }
}
