package br.duelo.sombras;

import android.app.Activity;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int ESCOLHER_MUSICA = 1;
    private WebView jogo;
    private ValueCallback<Uri[]> escolha;
    private TextToSpeech narradora;
    private volatile boolean vozPronta;
    private final Rede rede = new Rede((tipo, dado) -> runOnUiThread(() ->
            jogo.evaluateJavascript("window.redeEvento&&window.redeEvento("
                    + JSONObject.quote(tipo) + "," + JSONObject.quote(dado) + ")", null)));

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        jogo = new WebView(this);
        narradora = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            narradora.setLanguage(new Locale("pt", "BR"));
            vozPronta = true;
        });
        WebSettings s = jogo.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true); // salva o progresso
        s.setMediaPlaybackRequiresUserGesture(false);
        // a página é a do próprio aplicativo; a rede só é usada entre os dois celulares
        jogo.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return !url.startsWith("file:///android_asset/");
            }
        });
        // "Adicionar do celular": abre o seletor de músicas
        jogo.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> resposta, FileChooserParams p) {
                if (escolha != null) escolha.onReceiveValue(null);
                escolha = resposta;
                Intent pedido = new Intent(Intent.ACTION_GET_CONTENT);
                pedido.addCategory(Intent.CATEGORY_OPENABLE);
                pedido.setType("audio/*");
                pedido.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try {
                    startActivityForResult(pedido, ESCOLHER_MUSICA);
                } catch (Exception e) {
                    escolha = null;
                    return false;
                }
                return true;
            }
        });
        jogo.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void sair() { runOnUiThread(() -> finishAndRemoveTask()); }
            @JavascriptInterface
            public String hospedar() { return rede.hospedar(); }
            @JavascriptInterface
            public void conectar(String ip) { rede.conectar(ip); }
            @JavascriptInterface
            public void enviar(String texto) { rede.enviar(texto); }
            @JavascriptInterface
            public void fechar() { rede.fechar(); }
            @JavascriptInterface
            public void falar(String texto, int voz) { narrar(texto, voz); }
            @JavascriptInterface
            public void dizer(String texto) {
                if (!vozPronta) return;
                narradora.setPitch(0.75f); // fala de personagem, mais grave
                narradora.setSpeechRate(1.0f);
                narradora.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "fala");
            }
            @JavascriptInterface
            public void calar() { if (vozPronta) narradora.stop(); }
            @JavascriptInterface
            public boolean falando() { return vozPronta && narradora.isSpeaking(); }
        }, "Android");
        setContentView(jogo);
        jogo.loadUrl("file:///android_asset/index.html");
    }

    /** Fala com a melhor voz em português do celular, uma frase de cada vez. */
    private void narrar(String texto, int indice) {
        if (!vozPronta) return;
        try {
            boolean conectado = temInternet();
            List<Voice> vozes = new ArrayList<>();
            for (Voice v : narradora.getVoices()) {
                if (!"pt".equals(v.getLocale().getLanguage()) && !"por".equals(v.getLocale().getLanguage()))
                    continue;
                if (!"BR".equalsIgnoreCase(v.getLocale().getCountry())
                        && !"BRA".equalsIgnoreCase(v.getLocale().getCountry())) continue;
                if (v.isNetworkConnectionRequired() && !conectado) continue;
                if (v.getFeatures() != null
                        && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                vozes.add(v);
            }
            // as vozes "de rede" e de maior qualidade soam bem menos robóticas
            Collections.sort(vozes, (x, y) -> {
                if (x.isNetworkConnectionRequired() != y.isNetworkConnectionRequired())
                    return x.isNetworkConnectionRequired() ? -1 : 1;
                if (x.getQuality() != y.getQuality()) return y.getQuality() - x.getQuality();
                return x.getName().compareTo(y.getName());
            });
            if (!vozes.isEmpty()) narradora.setVoice(vozes.get(indice % vozes.size()));
        } catch (Exception ignorado) { }
        narradora.setPitch(1.0f);
        narradora.setSpeechRate(0.98f);
        narradora.stop();
        String[] frases = texto.split("(?<=[.!?:])\\s+");
        for (int i = 0; i < frases.length; i++) {
            narradora.speak(frases[i], TextToSpeech.QUEUE_ADD, null, "narracao" + i);
            if (i < frases.length - 1)
                narradora.playSilentUtterance(220, TextToSpeech.QUEUE_ADD, "pausa" + i);
        }
    }

    private boolean temInternet() {
        try {
            ConnectivityManager c = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkCapabilities r = c.getNetworkCapabilities(c.getActiveNetwork());
            return r != null && r.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    protected void onActivityResult(int pedido, int resultado, Intent dados) {
        if (pedido != ESCOLHER_MUSICA || escolha == null) return;
        Uri[] arquivos = null;
        if (resultado == RESULT_OK && dados != null) {
            if (dados.getClipData() != null) {
                arquivos = new Uri[dados.getClipData().getItemCount()];
                for (int i = 0; i < arquivos.length; i++)
                    arquivos[i] = dados.getClipData().getItemAt(i).getUri();
            } else if (dados.getData() != null) {
                arquivos = new Uri[] { dados.getData() };
            }
        }
        escolha.onReceiveValue(arquivos);
        escolha = null;
    }

    @Override
    protected void onDestroy() {
        rede.fechar();
        if (narradora != null) narradora.shutdown();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean foco) {
        super.onWindowFocusChanged(foco);
        if (foco) {
            jogo.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override protected void onPause() { super.onPause(); if (vozPronta) narradora.stop(); jogo.onPause(); jogo.pauseTimers(); }
    @Override protected void onResume() { super.onResume(); jogo.resumeTimers(); jogo.onResume(); }
}
