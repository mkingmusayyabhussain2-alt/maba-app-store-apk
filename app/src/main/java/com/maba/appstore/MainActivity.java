package com.maba.appstore;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

/**
 * MABA App Store — WebView wrapper (sirf Android framework, koi library nahi).
 *
 * Store ki website (https://maba-app-store-live.vercel.app/) app ke andar
 * khulti hai. Download aur file upload WebView ke andar hi handle hote hain:
 *  - Install button dabate hi APK DownloadManager se download hoti hai aur
 *    phir system install prompt khulta hai (unknown sources ki ijazat
 *    pehli dafa settings se leni hoti hai).
 *  - Release page (APK + icon) aur profile photo ke file input ke liye
 *    file picker khulta hai.
 */
public class MainActivity extends Activity {

    private static final String STORE_URL = "https://maba-app-store-live.vercel.app/";
    private static final String APP_UA_SUFFIX = " MABAAppStore/1.0";
    private static final String APK_MIME = "application/vnd.android.package-archive";
    private static final int REQ_UNKNOWN_SOURCES = 1001;
    private static final int REQ_FILE_CHOOSER = 1002;

    private WebView webView;
    private DownloadManager downloadManager;
    private long lastDownloadId = -1L;
    private Uri pendingInstallUri;

    /** File chooser (release page: APK/icon, profile photo) */
    private ValueCallback<Uri[]> fileChooserCallback;

    private final BroadcastReceiver downloadCompleteReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
            if (id == lastDownloadId) {
                onDownloadFinished(id);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Splash theme se asli theme par aao (windowBackground splash dikhata hai)
        setTheme(R.style.Theme_MABAAppStore);
        super.onCreate(savedInstanceState);

        downloadManager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);

        webView = new WebView(this);
        setContentView(webView);
        setupWebView();

        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(downloadCompleteReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(downloadCompleteReceiver, filter);
        }

        if (savedInstanceState == null) {
            webView.loadUrl(STORE_URL);
        }
    }

    private void setupWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        // Website ko batane ke liye ke ye MABA App hai — InstallButton is
        // se pehchan kar blob ki bajaye seedha download URL deta hai.
        settings.setUserAgentString(settings.getUserAgentString() + APP_UA_SUFFIX);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                // http/https store ke andar; baaki schemes (tel:, mailto:,
                // wa.me waghera) bahar wali app mein kholo.
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Ye link nahi khul saka.",
                            Toast.LENGTH_SHORT).show();
                }
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                // Sirf main frame ki error par offline page dikhao.
                if (request.isForMainFrame()) {
                    view.loadDataWithBaseURL(null, ERROR_HTML, "text/html", "utf-8", null);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            // File upload: release page (APK + icon) aur profile photo.
            @Override
            public boolean onShowFileChooser(WebView view,
                                             ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileChooserCallback != null) {
                    fileChooserCallback.onReceiveValue(null);
                }
                fileChooserCallback = callback;
                String[] acceptTypes = params.getAcceptTypes();
                String mime = "*/*";
                if (acceptTypes.length == 1 && acceptTypes[0] != null && !acceptTypes[0].isEmpty()) {
                    mime = acceptTypes[0];
                }
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType(mime);
                if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                try {
                    startActivityForResult(
                            Intent.createChooser(intent, "File chuno"), REQ_FILE_CHOOSER);
                } catch (Exception e) {
                    fileChooserCallback = null;
                    return false;
                }
                return true;
            }
        });

        webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition,
                                        String mimeType, long contentLength) {
                startDownload(url, contentDisposition, mimeType);
            }
        });
    }

    /** APK (ya koi aur file) DownloadManager se download karo. */
    private void startDownload(String url, String contentDisposition, String mimeType) {
        try {
            String fileName = URLUtil.guessFileName(url, contentDisposition, mimeType);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url))
                    .setTitle(fileName)
                    .setDescription("MABA App Store se download ho raha hai")
                    .setMimeType(mimeType != null ? mimeType : APK_MIME)
                    .setNotificationVisibility(
                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(
                            Environment.DIRECTORY_DOWNLOADS, fileName)
                    .setAllowedOverMetered(true)
                    .setAllowedOverRoaming(true);
            lastDownloadId = downloadManager.enqueue(request);
            Toast.makeText(this, "Download shuru ho gaya…", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Download shuru nahi ho saka.", Toast.LENGTH_SHORT).show();
        }
    }

    private void onDownloadFinished(long downloadId) {
        if (downloadManager == null) {
            return;
        }
        DownloadManager.Query query = new DownloadManager.Query().setFilterById(downloadId);
        Cursor cursor = downloadManager.query(query);
        if (cursor == null) {
            return;
        }
        try {
            if (!cursor.moveToFirst()) {
                return;
            }
            int status = cursor.getInt(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                return;
            }
            Uri uri = downloadManager.getUriForDownloadedFile(downloadId);
            if (uri == null) {
                return;
            }
            String fileName = cursor.getString(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE));
            String mime = cursor.getString(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE));
            // Sirf APK par install prompt; baaki files sirf download hoti hain.
            boolean isApk = (fileName != null && fileName.toLowerCase().endsWith(".apk"))
                    || APK_MIME.equals(mime);
            if (isApk) {
                installApk(uri);
            }
        } finally {
            cursor.close();
        }
    }

    /** APK install prompt — pehli dafa unknown sources ki ijazat mangta hai. */
    private void installApk(Uri uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !getPackageManager().canRequestPackageInstalls()) {
            pendingInstallUri = uri;
            Toast.makeText(this, R.string.install_blocked_message,
                    Toast.LENGTH_LONG).show();
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, REQ_UNKNOWN_SOURCES);
            return;
        }
        fireInstallIntent(uri);
    }

    private void fireInstallIntent(Uri uri) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, APK_MIME);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this,
                    "Install nahi khul saka — Downloads folder se APK kholo.",
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_UNKNOWN_SOURCES) {
            Uri uri = pendingInstallUri;
            pendingInstallUri = null;
            if (uri != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                    || getPackageManager().canRequestPackageInstalls())) {
                fireInstallIntent(uri);
            }
            return;
        }
        if (requestCode == REQ_FILE_CHOOSER) {
            if (fileChooserCallback == null) {
                return;
            }
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int count = data.getClipData().getItemCount();
                    results = new Uri[count];
                    for (int i = 0; i < count; i++) {
                        results[i] = data.getClipData().getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    results = new Uri[]{data.getData()};
                }
            }
            fileChooserCallback.onReceiveValue(results);
            fileChooserCallback = null;
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Pehle WebView history, phir app band.
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(downloadCompleteReceiver);
        } catch (Exception e) {
            // Receiver pehle se unregister tha.
        }
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) {
            webView.saveState(outState);
        }
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        if (webView != null) {
            webView.restoreState(savedInstanceState);
        }
    }

    private static final String ERROR_HTML =
            "<html><head><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
            + "<style>body{background:#0A120C;color:#ECFDF5;font-family:sans-serif;"
            + "text-align:center;padding:60px 24px}"
            + "h1{font-size:20px} p{color:#A7F3D0}"
            + "button{background:#10B981;color:#022C22;border:0;border-radius:999px;"
            + "padding:12px 28px;font-size:16px;font-weight:bold}</style>"
            + "</head><body><h1>Internet nahi mil raha</h1>"
            + "<p>MABA App Store khul nahi saka. Internet check kar ke dobara try karo.</p>"
            + "<button onclick=\"window.location.reload()\">Dobara try karo</button>"
            + "</body></html>";
}
