package uz.daftar.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_AUDIO = 77;
    private static final long REFRESH_AFTER_MS = 30L * 60L * 1000L;

    private WebView webView;
    private String startUrl;
    private String shimJs = "";
    private boolean docStartOk = false;
    private boolean usingFallback = false;
    private long stoppedAt = 0;

    private TextToSpeech tts;
    private boolean ttsReady = false;
    private final List<Runnable> ttsQueue = new ArrayList<Runnable>();

    private SpeechRecognizer recognizer;
    private String pendingLang = null;
    private boolean pendingInterim = false;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        startUrl = getString(R.string.start_url);
        if (!startUrl.endsWith("/")) startUrl = startUrl + "/";
        shimJs = readAsset("shim.js");

        webView = new WebView(this);
        webView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        webView.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        setContentView(webView);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setSupportMultipleWindows(false);

        webView.addJavascriptInterface(new Bridge(), "DaftarNative");

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(
                        webView, shimJs, new HashSet<String>(Arrays.asList("*")));
                docStartOk = true;
            } catch (Throwable t) {
                docStartOk = false;
            }
        }

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (!docStartOk) view.evaluateJavascript(shimJs, null);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (!docStartOk) view.evaluateJavascript(shimJs, null);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                String sc = u.getScheme();
                if ("http".equals(sc) || "https".equals(sc)) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (Exception ignored) { }
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) loadFallback();
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse resp) {
                if (request.isForMainFrame() && resp.getStatusCode() >= 400) loadFallback();
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                                == PackageManager.PERMISSION_GRANTED) {
                            request.grant(request.getResources());
                        } else {
                            request.deny();
                            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
                        }
                    }
                });
            }
        });

        initTts();
        loadStart();
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            return c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    private void loadStart() {
        usingFallback = false;
        webView.getSettings().setCacheMode(isOnline()
                ? WebSettings.LOAD_NO_CACHE : WebSettings.LOAD_CACHE_ELSE_NETWORK);
        webView.loadUrl(startUrl);
    }

    private void loadFallback() {
        if (usingFallback) return;
        usingFallback = true;
        String html = readAsset("index.html");
        webView.loadDataWithBaseURL(startUrl, html, "text/html", "UTF-8", null);
    }

    private String readAsset(String name) {
        try {
            InputStream in = getAssets().open(name);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            in.close();
            return out.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        stoppedAt = System.currentTimeMillis();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (webView == null || stoppedAt == 0) return;
        long away = System.currentTimeMillis() - stoppedAt;
        if ((usingFallback && isOnline()) || away > REFRESH_AFTER_MS) loadStart();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (tts != null) { tts.stop(); tts.shutdown(); }
        destroyRecognizer();
        if (webView != null) { webView.destroy(); }
        super.onDestroy();
    }

    private void js(final String code) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (webView != null) webView.evaluateJavascript(code, null);
            }
        });
    }

    /* ---------- TTS ---------- */

    private void initTts() {
        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                if (status != TextToSpeech.SUCCESS) return;
                ttsReady = true;
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {
                        js("window.__tts&&window.__tts.start('" + id + "')");
                    }
                    @Override public void onDone(String id) {
                        js("window.__tts&&window.__tts.end('" + id + "')");
                    }
                    @Override public void onError(String id) {
                        js("window.__tts&&window.__tts.error('" + id + "')");
                    }
                });
                List<Runnable> q = new ArrayList<Runnable>(ttsQueue);
                ttsQueue.clear();
                for (Runnable r : q) r.run();
            }
        });
    }

    private void doSpeak(String id, String text, String lang, double rate, double pitch) {
        Locale loc = Locale.forLanguageTag(lang == null || lang.isEmpty() ? "en-US" : lang);
        int r = tts.setLanguage(loc);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.US);
        }
        tts.setSpeechRate((float) rate);
        tts.setPitch((float) pitch);
        int res = tts.speak(text, TextToSpeech.QUEUE_ADD, new Bundle(), id);
        if (res != TextToSpeech.SUCCESS) js("window.__tts&&window.__tts.error('" + id + "')");
    }

    /* ---------- STT ---------- */

    private void destroyRecognizer() {
        if (recognizer != null) {
            try { recognizer.cancel(); } catch (Exception ignored) { }
            try { recognizer.destroy(); } catch (Exception ignored) { }
            recognizer = null;
        }
    }

    private void sttFail(String name) {
        js("window.__stt&&(window.__stt.error('" + name + "'),window.__stt.end())");
    }

    private void startListening(String lang, boolean interim) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { sttFail("service-not-allowed"); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingLang = lang;
            pendingInterim = interim;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        destroyRecognizer();
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float rmsdB) { }
            @Override public void onBufferReceived(byte[] buffer) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onEvent(int eventType, Bundle params) { }

            @Override
            public void onPartialResults(Bundle b) {
                ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (l != null && !l.isEmpty()) {
                    js("window.__stt&&window.__stt.result(false," + JSONObject.quote(l.get(0)) + ")");
                }
            }

            @Override
            public void onResults(Bundle b) {
                ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (l != null && !l.isEmpty()) {
                    js("window.__stt&&window.__stt.result(true," + JSONObject.quote(l.get(0)) + ")");
                }
                js("window.__stt&&window.__stt.end()");
            }

            @Override
            public void onError(int code) {
                String name;
                switch (code) {
                    case SpeechRecognizer.ERROR_NO_MATCH:
                    case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: name = "no-speech"; break;
                    case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: name = "not-allowed"; break;
                    case SpeechRecognizer.ERROR_NETWORK:
                    case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: name = "network"; break;
                    case SpeechRecognizer.ERROR_AUDIO: name = "audio-capture"; break;
                    default: name = "aborted";
                }
                sttFail(name);
            }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, interim);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        recognizer.startListening(i);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_AUDIO) return;
        boolean ok = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (pendingLang != null) {
            String l = pendingLang;
            boolean in = pendingInterim;
            pendingLang = null;
            if (ok) startListening(l, in); else sttFail("not-allowed");
        }
    }

    /* ---------- JS <-> Java ---------- */

    private class Bridge {
        @JavascriptInterface
        public void speak(final String id, final String text, final String lang,
                          final double rate, final double pitch) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Runnable job = new Runnable() {
                        @Override public void run() { doSpeak(id, text, lang, rate, pitch); }
                    };
                    if (ttsReady) job.run(); else ttsQueue.add(job);
                }
            });
        }

        @JavascriptInterface
        public void cancel() {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    ttsQueue.clear();
                    if (tts != null) tts.stop();
                }
            });
        }

        @JavascriptInterface
        public void sttStart(final String lang, final boolean interim) {
            runOnUiThread(new Runnable() {
                @Override public void run() { startListening(lang, interim); }
            });
        }

        @JavascriptInterface
        public void sttStop() {
            runOnUiThread(new Runnable() {
                @Override public void run() { if (recognizer != null) recognizer.stopListening(); }
            });
        }

        @JavascriptInterface
        public void sttAbort() {
            runOnUiThread(new Runnable() {
                @Override public void run() { destroyRecognizer(); }
            });
        }

        @JavascriptInterface
        public boolean isDark() {
            return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
        }
    }
}
