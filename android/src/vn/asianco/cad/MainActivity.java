package vn.asianco.cad;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Window;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import android.webkit.JavascriptInterface;
import android.provider.MediaStore;
import android.content.ClipData;
import android.util.Base64;
import android.widget.Toast;
import java.util.HashMap;
import java.util.Map;

public class MainActivity extends Activity {
    static final String HOST = "appassets.androidplatform.net";
    static final String BASE = "https://" + HOST + "/";
    WebView web;
    ValueCallback<Uri[]> pick;
    Uri incoming;
    String incomingName = "ban-ve.dwg";
    boolean loaded = false;
    Uri camUri;

    public class Bridge {
        @JavascriptInterface
        public void shareText(String t) {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, t);
            startActivity(Intent.createChooser(i, "Gửi báo cáo"));
        }
        @JavascriptInterface
        public void shareImage(String b64, String name) {
            try {
                File dir = new File(getCacheDir(), "share"); dir.mkdirs();
                File f = new File(dir, name.replaceAll("[^A-Za-z0-9._-]", "_"));
                FileOutputStream o = new FileOutputStream(f); o.write(Base64.decode(b64, Base64.DEFAULT)); o.close();
                Uri u = Uri.parse("content://vn.asianco.cad.files/share/" + f.getName());
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("image/jpeg");
                i.putExtra(Intent.EXTRA_STREAM, u);
                i.setClipData(ClipData.newRawUri("", u));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(i, "Lưu / gửi ảnh"));
            } catch (Exception e) {
                runOnUiThread(new Runnable() { public void run() { Toast.makeText(MainActivity.this, "Không xuất được ảnh", Toast.LENGTH_LONG).show(); } });
            }
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (android.os.Build.VERSION.SDK_INT >= 21) getWindow().setStatusBarColor(Color.WHITE);
        if (android.os.Build.VERSION.SDK_INT >= 23) getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setTextZoom(100);
        s.setAllowFileAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        web.addJavascriptInterface(new Bridge(), "AsiancoApp");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                String path = u.getPath();
                if (path == null || path.equals("/")) path = "/index.html";
                try {
                    if (path.startsWith("/__incoming")) {
                        if (incoming == null) return null;
                        InputStream in = getContentResolver().openInputStream(incoming);
                        return resp("application/octet-stream", in);
                    }
                    InputStream in = getAssets().open("www" + path);
                    return resp(mime(path), in);
                } catch (Exception e) {
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<String, String>(), null);
                }
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                Uri u = Uri.parse(url);
                if (HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) {}
                return true;
            }
            @Override
            public void onPageFinished(WebView v, String url) {
                loaded = true;
                deliver();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (pick != null) pick.onReceiveValue(null);
                pick = cb;
                boolean img = false;
                for (String a : p.getAcceptTypes()) if (a != null && a.startsWith("image")) img = true;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(img ? "image/*" : "*/*");
                Intent ch = Intent.createChooser(i, img ? "Chụp hoặc chọn ảnh" : "Chọn bản vẽ DWG / DXF");
                camUri = null;
                if (img) {
                    camUri = Uri.parse("content://vn.asianco.cad.files/cam/cam_" + System.currentTimeMillis() + ".jpg");
                    Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    cam.putExtra(MediaStore.EXTRA_OUTPUT, camUri);
                    cam.setClipData(ClipData.newRawUri("", camUri));
                    cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    ch.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{cam});
                }
                try { startActivityForResult(ch, 7); }
                catch (Exception e) { pick = null; return false; }
                return true;
            }
        });
        handle(getIntent());
        web.loadUrl(BASE + "index.html");
    }

    static WebResourceResponse resp(String mime, InputStream in) {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Access-Control-Allow-Origin", "*");
        h.put("Cache-Control", "no-cache");
        return new WebResourceResponse(mime, mime.startsWith("text") || mime.contains("javascript") ? "utf-8" : null, 200, "OK", h, in);
    }

    static String mime(String p) {
        if (p.endsWith(".html")) return "text/html";
        if (p.endsWith(".js") || p.endsWith(".mjs") || p.endsWith(".cjs")) return "text/javascript";
        if (p.endsWith(".wasm")) return "application/wasm";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".json")) return "application/json";
        return "application/octet-stream";
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handle(i);
        deliver();
    }

    void handle(Intent i) {
        if (i == null) return;
        Uri u = null;
        if (Intent.ACTION_VIEW.equals(i.getAction())) u = i.getData();
        else if (Intent.ACTION_SEND.equals(i.getAction())) u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u == null) return;
        incoming = u;
        incomingName = nameOf(u);
    }

    String nameOf(Uri u) {
        String n = null;
        try {
            Cursor c = getContentResolver().query(u, null, null, null, null);
            if (c != null) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0 && c.moveToFirst()) n = c.getString(idx);
                c.close();
            }
        } catch (Exception ignored) {}
        if (n == null) n = u.getLastPathSegment();
        if (n == null) n = "ban-ve.dwg";
        return n;
    }

    void deliver() {
        if (!loaded || incoming == null) return;
        String n = incomingName.replace("\\", "").replace("'", "\\'");
        web.evaluateJavascript("window.openFromUrl && window.openFromUrl('/__incoming?t=" + System.currentTimeMillis() + "','" + n + "')", null);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 7 && pick != null) {
            Uri[] r = null;
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null && data.getClipData().getItemCount() > 0) r = new Uri[]{data.getClipData().getItemAt(0).getUri()};
                else if (data.getData() != null) r = new Uri[]{data.getData()};
            }
            if (r == null && res == RESULT_OK && camUri != null && Files.size(this, camUri) > 0) r = new Uri[]{camUri};
            pick.onReceiveValue(r);
            pick = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.backPressed ? window.backPressed() : false", new ValueCallback<String>() {
            public void onReceiveValue(String v) { if (!"true".equals(v)) MainActivity.super.onBackPressed(); }
        });
    }
}
