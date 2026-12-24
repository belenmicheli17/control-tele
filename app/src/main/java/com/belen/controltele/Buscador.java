package com.belen.controltele;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Encuentra la tele en el WiFi de casa cuando el router le cambió la dirección. */
class Buscador {
    /** Direcciones que aceptan el control; la que ya se usaba va primero. */
    static List<String> buscar(String anterior) {
        List<String> halladas = new CopyOnWriteArrayList<>();
        String red = red();
        if (red == null) return halladas;
        // Dos vueltas: con mala señal, la primera puede perderse
        for (int vuelta = 0; vuelta < 2 && halladas.isEmpty(); vuelta++) {
            ExecutorService hilos = Executors.newFixedThreadPool(64);
            for (int i = 1; i < 255; i++) {
                String ip = red + i;
                hilos.execute(() -> {
                    try (Socket s = new Socket()) {
                        s.connect(new InetSocketAddress(ip, 5555), 1200);
                        halladas.add(ip);
                    } catch (Exception nadie) { }
                });
            }
            hilos.shutdown();
            try { hilos.awaitTermination(12, TimeUnit.SECONDS); } catch (InterruptedException e) { return halladas; }
        }
        if (halladas.remove(anterior)) halladas.add(0, anterior);
        return halladas;
    }

    /** Los tres primeros números de la dirección del celu, por ejemplo "192.168.1.". */
    private static String red() {
        String otra = null;
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    String ip = a.getHostAddress(), r = ip.substring(0, ip.lastIndexOf('.') + 1);
                    if (n.getName().startsWith("wlan")) return r;
                    otra = r;
                }
        } catch (Exception sinRed) { }
        return otra;
    }
}
