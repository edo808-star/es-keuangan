package id.eskeuangan.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;

/**
 * ES Keuangan versi aplikasi Android.
 * Aplikasi web yang sama dibuka di WebView dari file di dalam APK (tidak butuh internet).
 * Data (IndexedDB) tersimpan di folder data aplikasi ini sendiri — TIDAK ikut terhapus
 * saat data/riwayat browser Chrome dihapus. Data hanya hilang jika aplikasi di-uninstall
 * atau "Hapus data" aplikasi ES Keuangan di Setelan.
 */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String URL_AWAL = "https://" + HOST + "/assets/www/index.html";
    private static final int REQ_PILIH_FILE = 41;

    private WebView web;
    private WebViewAssetLoader loader;
    private ValueCallback<Uri[]> callbackFile;
    private Uri uriKamera;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportMultipleWindows(false);
        s.setTextZoom(100);

        web.addJavascriptInterface(new Jembatan(), "AndroidBridge");
        web.setWebViewClient(new Klien());
        web.setWebChromeClient(new KlienChrome());

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(URL_AWAL);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        // Beri tahu aplikasi web bahwa pengguna kembali (mis. dari WhatsApp)
        web.evaluateJavascript("document.dispatchEvent(new Event('es-resume'))", null);
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        // Tutup lembar/dialog yang terbuka dulu; kalau tidak ada, keluar aplikasi
        web.evaluateJavascript("window.esKembali ? esKembali() : false", (hasil) -> {
            if (!"true".equals(hasil)) moveTaskToBack(true);
        });
    }

    /* ---------- Navigasi: link ke luar (WhatsApp, GitHub) dibuka di aplikasi lain ---------- */
    private class Klien extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
            return loader.shouldInterceptRequest(req.getUrl());
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
            Uri u = req.getUrl();
            if (HOST.equals(u.getHost())) return false;
            bukaLuar(u.toString());
            return true;
        }
    }

    private void bukaLuar(String url) {
        try {
            Intent i;
            if (url.startsWith("intent:")) i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
            else i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka tautan ini", Toast.LENGTH_SHORT).show();
        }
    }

    /* ---------- Pilih file (restore backup, gambar nota) + kamera ---------- */
    private class KlienChrome extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
            if (callbackFile != null) callbackFile.onReceiveValue(null);
            callbackFile = cb;
            uriKamera = null;
            Intent pilih = params.createIntent();
            pilih.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
            Intent chooser = Intent.createChooser(pilih, "Pilih file");

            boolean gambar = false;
            for (String t : params.getAcceptTypes()) if (t != null && t.startsWith("image")) gambar = true;
            if (gambar) {
                try {
                    File dir = new File(getCacheDir(), "kamera");
                    dir.mkdirs();
                    File f = new File(dir, "foto-" + System.currentTimeMillis() + ".jpg");
                    uriKamera = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".files", f);
                    Intent kamera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    kamera.putExtra(MediaStore.EXTRA_OUTPUT, uriKamera);
                    kamera.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    kamera.setClipData(ClipData.newRawUri("", uriKamera));
                    chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{kamera});
                } catch (Exception e) {
                    uriKamera = null;
                }
            }
            try {
                startActivityForResult(chooser, REQ_PILIH_FILE);
            } catch (Exception e) {
                callbackFile = null;
                return false;
            }
            return true;
        }
    }

    @Override
    protected void onActivityResult(int req, int hasil, Intent data) {
        super.onActivityResult(req, hasil, data);
        if (req != REQ_PILIH_FILE || callbackFile == null) return;
        Uri[] uris = null;
        if (hasil == RESULT_OK) {
            uris = WebChromeClient.FileChooserParams.parseResult(hasil, data);
            if ((uris == null || uris.length == 0) && uriKamera != null && ukuranKamera() > 0) uris = new Uri[]{uriKamera};
        }
        callbackFile.onReceiveValue(uris);
        callbackFile = null;
    }

    private long ukuranKamera() {
        try {
            File f = new File(new File(getCacheDir(), "kamera"), uriKamera.getLastPathSegment());
            return f.length();
        } catch (Exception e) {
            return 0;
        }
    }

    /* ---------- Jembatan JavaScript ↔ Android ---------- */
    private class Jembatan {
        /** Menu Bagikan Android: teks dan/atau file (base64) — mis. gambar nota atau file backup ke WhatsApp */
        @JavascriptInterface
        public void share(String teks, String judul, String filesJson) {
            try {
                ArrayList<Uri> uris = new ArrayList<>();
                String tipe = "text/plain";
                JSONArray arr = new JSONArray(filesJson == null || filesJson.isEmpty() ? "[]" : filesJson);
                File dir = new File(getCacheDir(), "bagikan");
                hapusIsi(dir);
                dir.mkdirs();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    File f = new File(dir, namaAman(o.optString("name", "file")));
                    try (OutputStream out = new FileOutputStream(f)) {
                        out.write(Base64.decode(o.getString("data"), Base64.DEFAULT));
                    }
                    uris.add(FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".files", f));
                    String t = o.optString("type", "");
                    tipe = (i == 0) ? (t.isEmpty() ? "*/*" : t) : (tipe.equals(t) ? tipe : "*/*");
                }
                Intent i;
                if (uris.size() > 1) {
                    i = new Intent(Intent.ACTION_SEND_MULTIPLE);
                    i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                } else {
                    i = new Intent(Intent.ACTION_SEND);
                    if (uris.size() == 1) i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
                }
                i.setType(tipe);
                if (teks != null && !teks.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, teks);
                if (!uris.isEmpty()) {
                    ClipData clip = ClipData.newRawUri("", uris.get(0));
                    for (int k = 1; k < uris.size(); k++) clip.addItem(new ClipData.Item(uris.get(k)));
                    i.setClipData(clip);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
                Intent chooser = Intent.createChooser(i, judul == null || judul.isEmpty() ? "Bagikan" : judul);
                runOnUiThread(() -> startActivity(chooser));
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Gagal membagikan: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }

        /** Simpan file ke folder Download. Hasil: "ok", atau "bagikan" jika Android lama (dibuka menu Bagikan) */
        @JavascriptInterface
        public String saveFile(String nama, String mime, String base64) {
            if (Build.VERSION.SDK_INT < 29) {
                JSONArray arr = new JSONArray();
                try {
                    arr.put(new JSONObject().put("name", nama).put("type", mime).put("data", base64));
                } catch (Exception ignored) { }
                share("", nama, arr.toString());
                return "bagikan";
            }
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, namaAman(nama));
                v.put(MediaStore.Downloads.MIME_TYPE, mime);
                v.put(MediaStore.Downloads.RELATIVE_PATH, "Download/");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return "gagal";
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    out.write(Base64.decode(base64, Base64.DEFAULT));
                }
                return "ok";
            } catch (Exception e) {
                return "gagal";
            }
        }

        @JavascriptInterface
        public int versionCode() {
            try {
                PackageInfo p = getPackageManager().getPackageInfo(getPackageName(), 0);
                return p.versionCode;
            } catch (Exception e) {
                return 0;
            }
        }

        @JavascriptInterface
        public void openUrl(String url) {
            runOnUiThread(() -> bukaLuar(url));
        }
    }

    private static String namaAman(String n) {
        String s = (n == null ? "file" : n).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        return s.isEmpty() ? "file" : s;
    }

    private static void hapusIsi(File dir) {
        File[] isi = dir.listFiles();
        if (isi == null) return;
        for (File f : isi) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }
}
