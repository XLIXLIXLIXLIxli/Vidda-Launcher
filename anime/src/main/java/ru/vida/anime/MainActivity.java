package ru.vida.anime;

import android.app.*;
import android.os.Bundle;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.view.*;
import android.webkit.*;
import android.widget.*;

public class MainActivity extends Activity {
    private WebView web;
    private FrameLayout root;
    private LinearLayout bar;
    private TextView status;
    private Button series;
    private View custom;
    private WebChromeClient.CustomViewCallback customCallback;
    private SharedPreferences prefs;
    private int episode;
    private boolean expanded;
    private static final String HOST = "kodikplayer.com";

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("watch", MODE_PRIVATE);
        episode = prefs.getInt("episode", 524);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(15,18,26));
        setContentView(root);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column);
        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(12,4,12,4);
        column.addView(bar);
        button("‹", () -> openEpisode(Math.max(1, episode-1)));
        series = button("Серия " + episode, () -> chooseEpisode());
        button("›", () -> openEpisode(episode+1));
        button("Обновить", () -> openEpisode(episode));
        button("На весь экран", () -> { enterFullscreen(); });
        button("Помощь", () -> new AlertDialog.Builder(this).setTitle("Просмотр с субтитрами")
            .setMessage("Встроен iframe Kodik с субтитрами. Видео запускается автоматически.\n\nСтрелки и OK — навигация. Назад — выход из полноэкранного режима. При необходимости используйте мышь или аэромышь.\n\nПри проверке «Я не робот» подтвердите её на экране. При ошибке региона проверьте исключения VPN. Сохраняется последняя серия, позицию видео хранит плеер.")
            .setPositiveButton("Понятно", null).show());
        status = new TextView(this);
        status.setTextColor(Color.LTGRAY);
        status.setTextSize(12);
        column.addView(status);
        web = new WebView(this);
        column.addView(web, new LinearLayout.LayoutParams(-1,0,1));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,true);
        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) {
            String qualityScript = "(function(){function install(){var style=document.createElement('style');"
                + "style.textContent='.vida-video-playing .fp-big-play{display:none!important}';"
                + "document.head.appendChild(style);function sync(){var v=document.querySelector('video');var playing=!!v&&!v.paused&&!v.ended;document.querySelectorAll('.fp-big-play').forEach(function(el){if(playing)el.style.setProperty('display','none','important');else el.style.removeProperty('display');});}['playing','pause','ended','timeupdate'].forEach(function(e){document.addEventListener(e,sync,true);});sync();}if(document.head)install();else document.addEventListener('DOMContentLoaded',install,{once:true});})();"
                + "(function(){setTimeout(function(){var e=document.elementFromPoint(innerWidth/2,innerHeight/2);console.log('VIDA_QUALITY: ancestor '+e.parentElement.parentElement.outerHTML.slice(0,1600));},8000);var tries=0,clicked=false;var timer=setInterval(function(){"
                + "if(++tries>120){console.log('VIDA_QUALITY: timeout');clearInterval(timer);return;}"
                + "var q=document.querySelector('.fp-quality-dropdown div[data-quality=\"720\"]');if(!q)return;"
                + "if(q.classList.contains('blocked')){console.log('VIDA_QUALITY: blocked');clearInterval(timer);return;}"
                + "if(q.classList.contains('current')){console.log('VIDA_QUALITY: selected 720');clearInterval(timer);return;}"
                + "if(!clicked){q.click();clicked=true;}"
                + "},500);})();";
            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web, qualityScript,
                java.util.Collections.singleton("https://kodikplayer.com"));
            android.util.Log.i("VidaQuality", "Document-start injection supported");
        } else {
            android.util.Log.w("VidaQuality", "Document-start injection unavailable");
            Toast.makeText(this,"Для автовыбора 720p обновите Android System WebView",Toast.LENGTH_LONG).show();
        }
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest r) {
                if (!r.isForMainFrame()) return false;
                Uri u = r.getUrl();
                if ("https".equals(u.getScheme()) && HOST.equals(u.getHost())) {

                    return false;
                }
                Toast.makeText(MainActivity.this,"Внешняя ссылка не открыта",Toast.LENGTH_SHORT).show();
                return true;
            }
            @Override public void onPageFinished(WebView view, String url) {

                status.setText("Kodik iframe • Серия " + episode);
                CookieManager.getInstance().flush();


            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if(r.isForMainFrame()) status.setText("Не удалось загрузить сайт. Проверьте интернет/VPN и нажмите «Обновить».");
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage message) {
                if(message.message().startsWith("VIDA_QUALITY:")) android.util.Log.i("VidaQuality",message.message());
                return true;
            }
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if(custom != null) { callback.onCustomViewHidden(); return; }
                custom = view; customCallback = callback;
                root.addView(view,new FrameLayout.LayoutParams(-1,-1));
                immersive();
            }
            @Override public void onHideCustomView() { hideVideo(); }
        });
        openEpisode(episode);
        web.requestFocus();
    }
    private Button button(String title, Runnable action) {
        Button b = new Button(this); b.setText(title); b.setTextSize(14);
        b.setOnClickListener(v -> action.run()); bar.addView(b); return b;
    }
    private void enterFullscreen() {
        expanded=true;
        bar.setVisibility(View.GONE);
        status.setVisibility(View.GONE);
        immersive();
        web.requestFocus();
    }
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(5894);
    }
    private void openEpisode(int n) {
        episode = n; series.setText("Серия "+n);
        prefs.edit().putInt("episode",n).apply();
        status.setText("Загрузка серии "+n+"…");
        String source = "https://kodikplayer.com/serial/33137/3d25fea41191255cfc695de55d4cd555/720p"
            + "?season=1&episode="+n+"&only_season=true&only_episode=true";
        String html="<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'><style>html,body{margin:0;width:100%;height:100%;background:#000}iframe{border:0;width:100%;height:100%}</style></head><body>"
            + "<iframe src='"+source.replace("&","&amp;")+"' allowfullscreen allow='autoplay; fullscreen; encrypted-media; picture-in-picture'></iframe>"
            + "<script>var f=document.querySelector('iframe'),timer,n=0;function stop(){clearInterval(timer);}"
            + "window.addEventListener('message',function(e){if(e.source!==f.contentWindow||e.origin!=='https://kodikplayer.com')return;if(e.data&&(e.data.key==='kodik_player_video_started'||e.data.key==='kodik_player_play'))stop();});"
            + "f.addEventListener('load',function(){stop();n=0;timer=setInterval(function(){if(++n>30){stop();return;}f.contentWindow.postMessage({key:'kodik_player_api',value:{method:'play'}},'https://kodikplayer.com');},1000);});</script></body></html>";
        web.loadDataWithBaseURL("https://vida.invalid/",html,"text/html","UTF-8",null);
        enterFullscreen();
    }
    private void chooseEpisode() {
        EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(episode)); input.selectAll();
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Номер серии").setView(input)
            .setNegativeButton("Отмена",null).setPositiveButton("Открыть",null).create();
        d.setOnShowListener(v -> d.getButton(-1).setOnClickListener(w -> {
            try { int n=Integer.parseInt(input.getText().toString());
                if(n<1 || n>10000) throw new NumberFormatException();
                openEpisode(n); d.dismiss();
            } catch(NumberFormatException e) { input.setError("Введите номер от 1 до 10000"); }
        })); d.show();
    }
    private void hideVideo() {
        if(custom != null) { root.removeView(custom); custom=null;
            WebChromeClient.CustomViewCallback cb=customCallback; customCallback=null; cb.onCustomViewHidden(); }
        if(!expanded) getWindow().getDecorView().setSystemUiVisibility(0);
    }
    @Override public void onBackPressed() {
        if(custom != null) { hideVideo(); return; }
        if(expanded) { expanded=false; bar.setVisibility(View.VISIBLE); status.setVisibility(View.VISIBLE); getWindow().getDecorView().setSystemUiVisibility(0); series.requestFocus(); return; }
        new AlertDialog.Builder(this).setMessage("Закрыть Vida Anime?").setNegativeButton("Остаться",null).setPositiveButton("Закрыть",(d,w)->finish()).show();
    }
    @Override protected void onPause() { web.onPause(); CookieManager.getInstance().flush(); super.onPause(); }
    @Override protected void onResume() { super.onResume(); if(web!=null) web.onResume(); }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
}
