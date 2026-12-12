package id.sutan.musenatix;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

// Tiap slot berjalan di proses sendiri dengan direktori data WebView
// sendiri, jadi sesi login tiap akun terpisah dan bisa aktif bersamaan.
abstract class SlotBaseActivity extends Activity {
    abstract int slotIndex();
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (Build.VERSION.SDK_INT >= 28) {
            try { WebView.setDataDirectorySuffix("slot" + slotIndex()); }
            catch (Exception ignored) {}
        }
        super.onCreate(savedInstanceState);
        String name = getIntent().getStringExtra("name");
        if (name == null) name = "Akun " + (slotIndex() + 1);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(13, 16, 32));
        Button back = new Button(this);
        back.setText("← Kembali — " + name);
        back.setOnClickListener(v -> finish());
        root.addView(back);
        TextView note = new TextView(this);
        note.setText("Sesi slot ini terpisah. Login manual sekali, tetap aktif walau slot lain dipakai.");
        note.setTextColor(Color.rgb(170, 176, 200));
        note.setTextSize(12);
        note.setPadding(24, 12, 24, 12);
        root.addView(note);
        webView = new WebView(this);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient());
        webView.loadUrl("https://muse.ai");
        root.addView(webView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}

