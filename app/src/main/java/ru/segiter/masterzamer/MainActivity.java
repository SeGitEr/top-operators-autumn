package ru.segiter.masterzamer;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintManager;
import android.print.PrintAttributes;
import android.webkit.*;
import android.widget.Toast;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private static final String HOME = "file:///android_asset/index.html";
    private WebView web, printView;
    private AppUpdater updater;
    private ValueCallback<Uri[]> chooser;
    private String pendingBackup;
    private String pendingVoiceField;
    private android.speech.tts.TextToSpeech guideTts;
    private boolean guideTtsReady;
    private String queuedGuideToken, queuedGuideTitle;
    private final android.os.Handler guideHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final int FIELD_VOICE = 105;
    private static final int PICK = 101, SAVE = 102, VOICE = 103;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff163c51);
        getWindow().setNavigationBarColor(0xff163c51);
        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.addJavascriptInterface(new Native(), "AndroidApp");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !HOME.equals(r.getUrl().toString());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return !HOME.equals(url); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = callback;
                try { startActivityForResult(params.createIntent(), PICK); }
                catch (Exception ex) { chooser.onReceiveValue(null); chooser = null; toast("Не удалось открыть файлы"); }
                return true;
            }
        });
        setContentView(web);
        web.loadUrl(HOME);
        guideTts = new android.speech.tts.TextToSpeech(this, status -> {
            guideHandler.post(() -> {
                if (guideTts == null || isDestroyed()) return;
                guideTtsReady = status == android.speech.tts.TextToSpeech.SUCCESS
                    && guideTts.setLanguage(new java.util.Locale("ru","RU")) >= 0;
            });
        });
        guideTts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) { guideHandler.post(() -> launchGuideVoice(id)); }
            @Override public void onError(String id) { guideHandler.post(() -> launchGuideVoice(id)); }
        });
        updater = new AppUpdater(this);
        web.postDelayed(() -> { if (!isFinishing() && updater != null) updater.check(false); }, 1800);
    }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
    public class Native {
        @JavascriptInterface public void saveBackup(String json) { runOnUiThread(() -> {
            pendingBackup = json;
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, "master-zamer-backup.json");
            try { startActivityForResult(i, SAVE); } catch (Exception ex) { pendingBackup = null; toast("Не удалось открыть сохранение"); }
        }); }
        @JavascriptInterface public void printReport(String html) { runOnUiThread(() -> {
            if (printView != null) printView.destroy();
            printView = new WebView(MainActivity.this);
            printView.getSettings().setJavaScriptEnabled(false);
            printView.getSettings().setAllowFileAccess(false);
            printView.getSettings().setBlockNetworkLoads(true);
            printView.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String url) {
                    PrintManager manager = (PrintManager)getSystemService(PRINT_SERVICE);
                    manager.print("Мастер Замер — замерный лист", v.createPrintDocumentAdapter("Замерный лист"), new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
                }
            });
            printView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
        }); }
        @JavascriptInterface public void dial(String number) { runOnUiThread(() -> {
            if (number == null || !number.matches("[+0-9]{1,25}")) return;
            try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + number))); }
            catch (Exception e) { toast("Не удалось открыть телефон"); }
        }); }
        @JavascriptInterface public void speakGuide(String token, String title) { runOnUiThread(() -> {
            if (token == null || !token.matches("[0-9]{1,12}") || pendingVoiceField != null || queuedGuideToken != null) {
                if (token != null) sendFieldVoice(token, ""); return;
            }
            queuedGuideToken=token; queuedGuideTitle=title;
            if (guideTtsReady && guideTts != null) {
                int r=guideTts.speak(title==null?"Назовите значение":title,android.speech.tts.TextToSpeech.QUEUE_FLUSH,null,token);
                if (r==android.speech.tts.TextToSpeech.SUCCESS) {
                    guideHandler.postDelayed(() -> launchGuideVoice(token), 6000); return;
                }
            }
            launchGuideVoice(token);
        }); }
        @JavascriptInterface public void speakField(String token, String title) { runOnUiThread(() -> {
            if (token == null || !token.matches("[0-9]{1,12}") || pendingVoiceField != null) return;
            pendingVoiceField = token;
            Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                .putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, title == null ? "Продиктуйте значение" : title)
                .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            try { startActivityForResult(i, FIELD_VOICE); }
            catch (Exception ex) { pendingVoiceField = null; sendFieldVoice(token, ""); toast("Голосовой ввод недоступен на этом устройстве"); }
        }); }
        @JavascriptInterface public void speakNote() { runOnUiThread(() -> {
            Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                .putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Продиктуйте комментарий к замеру");
            try { startActivityForResult(i, VOICE); } catch (Exception ex) { toast("Голосовой ввод недоступен на этом устройстве"); }
        }); }
        @JavascriptInterface public void openMap(String address) { runOnUiThread(() -> {
            if (address == null || address.trim().isEmpty()) return;
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(address)))); }
            catch (Exception ex) { toast("Не найдено приложение карт"); }
        }); }
        @JavascriptInterface public void openUpdates() { runOnUiThread(() -> { if (updater != null) updater.check(true); }); }
    }
    private void launchGuideVoice(String token) {
        if (isDestroyed() || token == null || !token.equals(queuedGuideToken)) return;
        String title=queuedGuideTitle; queuedGuideToken=null; queuedGuideTitle=null;
        if (guideTts != null) guideTts.stop();
        new Native().speakField(token,title);
    }
    private void sendFieldVoice(String token, String value) {
        if (web != null && token != null) web.evaluateJavascript("if(typeof receiveFieldVoice==='function')receiveFieldVoice(" + org.json.JSONObject.quote(token) + "," + org.json.JSONObject.quote(value == null ? "" : value) + ");", null);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent intent) {
        super.onActivityResult(requestCode, resultCode, intent);
        if (requestCode == AppUpdater.PERMISSION_REQUEST) { if (updater != null) updater.permissionReturned(); return; }
        if (requestCode == PICK && chooser != null) {
            chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, intent)); chooser = null;
        } else if (requestCode == FIELD_VOICE) {
            String token = pendingVoiceField; pendingVoiceField = null;
            String value = "";
            if (resultCode == RESULT_OK && intent != null) {
                java.util.ArrayList<String> results = intent.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
                if (results != null && !results.isEmpty()) value = results.get(0);
            }
            sendFieldVoice(token, value);
        } else if (requestCode == VOICE) {
            if (resultCode == RESULT_OK && intent != null) {
                java.util.ArrayList<String> results = intent.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
                if (results != null && !results.isEmpty() && web != null)
                    web.evaluateJavascript("if(typeof receiveVoice==='function')receiveVoice(" + org.json.JSONObject.quote(results.get(0)) + ");", null);
            }
        } else if (requestCode == SAVE) {
            if (resultCode == RESULT_OK && intent != null && intent.getData() != null && pendingBackup != null) {
                try (OutputStream out = getContentResolver().openOutputStream(intent.getData(), "wt")) {
                    if (out == null) throw new Exception("No output stream");
                    out.write(pendingBackup.getBytes(StandardCharsets.UTF_8)); toast("Резервная копия сохранена");
                } catch (Exception e) { toast("Ошибка сохранения резервной копии"); }
            }
            pendingBackup = null;
        }
    }
    @Override public void onBackPressed() {
        web.evaluateJavascript("if(typeof nativeBack==='function')nativeBack();", null);
    }
    @Override protected void onDestroy() {
        guideHandler.removeCallbacksAndMessages(null);
        if (guideTts != null) { guideTts.stop(); guideTts.shutdown(); guideTts=null; }
        if (updater != null) updater.close();
        if (chooser != null) { chooser.onReceiveValue(null); chooser = null; }
        if (printView != null) printView.destroy();
        if (web != null) { web.removeJavascriptInterface("AndroidApp"); web.destroy(); }
        super.onDestroy();
    }
}
