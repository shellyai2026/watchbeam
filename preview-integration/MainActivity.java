package com.joe.watchbeam.preview;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    private static final int REQ_PICK_APK = 1001;
    private static final String VIRTUAL_HOST = "watchface.local";

    private WebView webView;
    private final ConcurrentHashMap<String, byte[]> loadedAssets = new ConcurrentHashMap<>();
    private final ExecutorService ioPool = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile File lastCachedApk = null;
    private volatile int loadGeneration = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window w = getWindow();
        w.setStatusBarColor(Color.parseColor("#0B101B"));
        w.setNavigationBarColor(Color.parseColor("#0B101B"));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0B101B"));
        root.setFitsSystemWindows(true);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#0B101B"));
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);

        webView.addJavascriptInterface(new Bridge(), "AndroidBridge");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (u != null && VIRTUAL_HOST.equals(u.getHost())) {
                    String path = u.getPath();
                    if (path == null || "/".equals(path) || "/index.html".equals(path)) {
                        try {
                            InputStream is = getAssets().open("runner.html");
                            return new WebResourceResponse("text/html", "UTF-8", is);
                        } catch (Exception e) {
                            return null;
                        }
                    }
                    String key = path.startsWith("/") ? path.substring(1) : path;
                    byte[] data = loadedAssets.get(key);
                    if (data != null) {
                        String mime = key.endsWith(".xml") ? "application/xml"
                                : key.endsWith(".png") ? "image/png"
                                : "application/octet-stream";
                        return new WebResourceResponse(mime, key.endsWith(".xml") ? "UTF-8" : null,
                                new ByteArrayInputStream(data));
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }
        });

        root.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        webView.loadUrl("https://" + VIRTUAL_HOST + "/index.html");
        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        Uri uri = null;
        if (Intent.ACTION_SEND.equals(action)) {
            if (Build.VERSION.SDK_INT >= 33) {
                uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            } else {
                @SuppressWarnings("deprecation")
                Uri u = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                uri = u;
            }
        } else if (Intent.ACTION_VIEW.equals(action)) {
            uri = intent.getData();
        }
        if (uri != null) {
            final Uri target = uri;
            mainHandler.postDelayed(() -> loadApkFromUri(target), 450);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_APK && resultCode == RESULT_OK && data != null && data.getData() != null) {
            loadApkFromUri(data.getData());
        }
    }

    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0);
                if (name != null && !name.trim().isEmpty()) return name.trim();
            }
        } catch (Exception ignored) {}
        String seg = uri.getLastPathSegment();
        if (seg != null && seg.contains("/")) seg = seg.substring(seg.lastIndexOf('/') + 1);
        return (seg != null && !seg.isEmpty()) ? seg : "watchface.apk";
    }

    private void loadApkFromUri(Uri uri) {
        evalJs("window.onNativeLoading && window.onNativeLoading()");
        ioPool.execute(() -> {
            try {
                String displayName = queryDisplayName(uri);
                String safeName = displayName.replaceAll("[^A-Za-z0-9._-]", "_");
                if (!safeName.toLowerCase(Locale.US).endsWith(".apk")) safeName += ".apk";

                File shareDir = new File(getCacheDir(), "shared_apks");
                if (!shareDir.exists()) shareDir.mkdirs();
                File[] old = shareDir.listFiles();
                if (old != null) {
                    for (File f : old) f.delete();
                }
                File cached = new File(shareDir, safeName);
                long fileSize = 0;
                try (InputStream in = getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(cached)) {
                    if (in == null) throw new Exception("Unable to open selected file.");
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        fileSize += n;
                    }
                }
                lastCachedApk = cached;

                ConcurrentHashMap<String, byte[]> nextAssets = new ConcurrentHashMap<>();
                List<String> drawables = new ArrayList<>();
                boolean hasWatchFaceXml = false;

                try (ZipInputStream zis = new ZipInputStream(new FileInputStream(cached))) {
                    ZipEntry ze;
                    byte[] buf = new byte[16384];
                    while ((ze = zis.getNextEntry()) != null) {
                        String name = ze.getName();
                        if ("res/raw/watchface.xml".equals(name)) {
                            nextAssets.put("watchface.xml", readAll(zis, buf));
                            hasWatchFaceXml = true;
                        } else if (name.startsWith("res/drawable") && name.toLowerCase(Locale.US).endsWith(".png")) {
                            String base = name.substring(name.lastIndexOf('/') + 1);
                            String key = base.substring(0, base.length() - 4);
                            byte[] png = readAll(zis, buf);
                            nextAssets.put("drawable/" + key + ".png", png);
                            if (!drawables.contains(key)) drawables.add(key);
                        }
                        zis.closeEntry();
                    }
                }
                Collections.sort(drawables);
                loadedAssets.clear();
                loadedAssets.putAll(nextAssets);
                int gen = ++loadGeneration;

                JSONObject payload = new JSONObject();
                payload.put("fileName", displayName);
                payload.put("fileSize", fileSize);
                payload.put("hasWatchFaceXml", hasWatchFaceXml);
                payload.put("gen", gen);
                JSONArray arr = new JSONArray();
                for (String d : drawables) arr.put(d);
                payload.put("drawables", arr);

                final String js = "window.onNativeApkLoaded(" + payload.toString() + ")";
                mainHandler.post(() -> evalJs(js));
            } catch (Exception e) {
                final String msg = e.getMessage() != null ? e.getMessage() : e.toString();
                mainHandler.post(() -> evalJs("window.onNativeError(" + JSONObject.quote(msg) + ")"));
            }
        });
    }

    private static byte[] readAll(InputStream in, byte[] buf) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int n;
        while ((n = in.read(buf)) > 0) baos.write(buf, 0, n);
        return baos.toByteArray();
    }

    private void evalJs(String script) {
        if (webView != null) {
            webView.evaluateJavascript(script, null);
        }
    }

    public class Bridge {
        @JavascriptInterface
        public void pickApk() {
            mainHandler.post(() -> {
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.setType("*/*");
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(
                        Intent.createChooser(intent, "Choose Watch Face APK (Samsung My Files recommended)"),
                        REQ_PICK_APK);
            });
        }

        @JavascriptInterface
        public void sendToWatchBeam() {
            mainHandler.post(() -> {
                File f = lastCachedApk;
                if (f == null || !f.exists()) {
                    Toast.makeText(MainActivity.this, "Load a watch face APK first.", Toast.LENGTH_SHORT).show();
                    return;
                }
                Uri contentUri = Uri.parse("content://" + ApkShareProvider.AUTHORITY + "/" + Uri.encode(f.getName()));
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("application/vnd.android.package-archive");
                send.putExtra(Intent.EXTRA_STREAM, contentUri);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setPackage("com.joe.watchbeam");
                try {
                    startActivity(send);
                } catch (Exception e) {
                    // Fallback to system share sheet if WatchBeam isn't found directly
                    send.setPackage(null);
                    startActivity(Intent.createChooser(send, "Send APK to WatchBeam"));
                }
            });
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ioPool.shutdownNow();
    }
}
