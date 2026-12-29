package br.duelo.sombras;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Partida entre dois celulares na mesma rede Wi-Fi: uma mensagem por linha. */
class Rede {
    interface Ouvinte { void evento(String tipo, String dado); }

    private static final int PORTA = 47800;
    private static final int LINHA_MAXIMA = 65536;

    private final Ouvinte ouvinte;
    private final ExecutorService envio = Executors.newSingleThreadExecutor();
    private ServerSocket servidor;
    private Socket conexao;
    private volatile int geracao;

    Rede(Ouvinte ouvinte) { this.ouvinte = ouvinte; }

    /** Endereço deste aparelho na rede local, ou vazio se não houver. */
    private static String endereco() {
        String reserva = "";
        try {
            for (NetworkInterface placa : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!placa.isUp() || placa.isLoopback()) continue;
                for (InetAddress a : Collections.list(placa.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    String nome = placa.getName();
                    if (nome.startsWith("wlan") || nome.startsWith("ap") || nome.startsWith("swlan"))
                        return a.getHostAddress();
                    if (!nome.startsWith("rmnet")) reserva = a.getHostAddress();
                }
            }
        } catch (Exception ignorado) { }
        return reserva;
    }

    synchronized String hospedar() {
        fechar();
        String ip = endereco();
        if (ip.isEmpty()) return "";
        final int minha = geracao;
        try {
            final ServerSocket s = new ServerSocket();
            s.setReuseAddress(true);
            s.bind(new InetSocketAddress(PORTA));
            servidor = s;
            new Thread(() -> {
                try {
                    Socket c = s.accept();
                    s.close(); // só um convidado por partida
                    atender(c, minha);
                } catch (Exception e) {
                    falhou(minha, "");
                }
            }).start();
        } catch (Exception e) {
            return "";
        }
        return ip;
    }

    synchronized void conectar(final String ip) {
        fechar();
        final int minha = geracao;
        new Thread(() -> {
            try {
                Socket c = new Socket();
                c.connect(new InetSocketAddress(ip, PORTA), 6000);
                atender(c, minha);
            } catch (Exception e) {
                falhou(minha, "não encontrei o outro celular.");
            }
        }).start();
    }

    private void atender(Socket c, int minha) throws Exception {
        synchronized (this) {
            if (minha != geracao) { c.close(); return; }
            conexao = c;
        }
        c.setTcpNoDelay(true);
        BufferedReader entrada = new BufferedReader(
                new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
        ouvinte.evento("conectado", "");
        StringBuilder linha = new StringBuilder();
        int ch;
        while (minha == geracao && (ch = entrada.read()) != -1) {
            if (ch == '\n') {
                ouvinte.evento("msg", linha.toString());
                linha.setLength(0);
            } else if (linha.length() < LINHA_MAXIMA) {
                linha.append((char) ch);
            } else {
                break;
            }
        }
        falhou(minha, "o outro jogador saiu.");
    }

    void enviar(final String texto) {
        final Socket c;
        synchronized (this) { c = conexao; }
        if (c == null) return;
        envio.execute(() -> {
            try {
                OutputStream saida = c.getOutputStream();
                saida.write((texto + "\n").getBytes(StandardCharsets.UTF_8));
                saida.flush();
            } catch (Exception ignorado) { }
        });
    }

    private void falhou(int minha, String motivo) {
        if (minha != geracao) return; // fechado por nós mesmos
        fechar();
        ouvinte.evento("erro", motivo);
    }

    synchronized void fechar() {
        geracao++;
        try { if (servidor != null) servidor.close(); } catch (Exception ignorado) { }
        try { if (conexao != null) conexao.close(); } catch (Exception ignorado) { }
        servidor = null;
        conexao = null;
    }
}
