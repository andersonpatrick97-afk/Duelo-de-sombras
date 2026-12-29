package br.duelo.sombras;

import android.app.Activity;
import android.content.Intent;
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
            narradora.setPitch(0.88f);
            narradora.setSpeechRate(0.93f);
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
            public void calar() { if (vozPronta) narradora.stop(); }
            @JavascriptInterface
            public boolean falando() { return vozPronta && narradora.isSpeaking(); }
        }, "Android");
        setContentView(jogo);
        jogo.loadUrl("file:///android_asset/index.html");
    }

    /** Fala com uma das vozes em português instaladas no celular. */
    private void narrar(String texto, int indice) {
        if (!vozPronta) return;
        try {
            List<String> nomes = new ArrayList<>();
            for (Voice v : narradora.getVoices())
                if (v.getLocale().getLanguage().startsWith("p") && "BR".equals(v.getLocale().getCountry())
                        && !v.isNetworkConnectionRequired())
                    nomes.add(v.getName());
            Collections.sort(nomes);
            if (indice > 0 && !nomes.isEmpty()) {
                String nome = nomes.get((indice - 1) % nomes.size());
                for (Voice v : narradora.getVoices())
                    if (v.getName().equals(nome)) narradora.setVoice(v);
            } else {
                narradora.setLanguage(new Locale("pt", "BR"));
            }
        } catch (Exception ignorado) { }
        narradora.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "narracao");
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
