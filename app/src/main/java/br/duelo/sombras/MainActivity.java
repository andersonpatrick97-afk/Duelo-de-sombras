package br.duelo.sombras;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

public class MainActivity extends Activity {
    private WebView jogo;

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        jogo = new WebView(this);
        WebSettings s = jogo.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true); // salva o progresso
        s.setMediaPlaybackRequiresUserGesture(false);
        // botão "Sair" do menu (a página é local, sem acesso à internet)
        jogo.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void sair() { runOnUiThread(() -> finishAndRemoveTask()); }
        }, "Android");
        setContentView(jogo);
        jogo.loadUrl("file:///android_asset/index.html");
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

    @Override protected void onPause() { super.onPause(); jogo.onPause(); jogo.pauseTimers(); }
    @Override protected void onResume() { super.onResume(); jogo.resumeTimers(); jogo.onResume(); }
}
