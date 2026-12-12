package id.sutan.musenatix;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    static class Account {
        String name;
        String email;
        int token;
        boolean active;
        boolean selected;
        Account(String n, String e, int t, boolean a, boolean s) {
            name = n; email = e; token = t; active = a; selected = s;
        }
    }

    private SharedPreferences prefs;
    private final List<Account> accounts = new ArrayList<>();
    private LinearLayout root;
    private LinearLayout content;
    private LinearLayout bottomNav;
    private WebView webView;
    private int page = 0;
    private boolean limeTheme;
    private String search = "";

    private int bg() { return limeTheme ? Color.rgb(8, 12, 8) : Color.rgb(13, 16, 32); }
    private int cardBg() { return limeTheme ? Color.rgb(20, 28, 18) : Color.rgb(28, 32, 56); }
    private int accent() { return limeTheme ? Color.rgb(163, 230, 53) : Color.rgb(129, 140, 248); }
    private int accent2() { return limeTheme ? Color.rgb(34, 197, 94) : Color.rgb(217, 70, 239); }
    private int muted() { return Color.rgb(170, 176, 200); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("musenatix", MODE_PRIVATE);
        limeTheme = prefs.getBoolean("lime", false);
        loadAccounts();
        buildShell();
        showPage(0);
    }

    private void loadAccounts() {
        accounts.clear();
        String raw = prefs.getString("accounts", "");
        if (raw == null || raw.isEmpty()) {
            accounts.add(new Account("Sutan", "akun utama", 100, true, true));
            accounts.add(new Account("Akun 2", "belum diisi", 0, false, false));
            accounts.add(new Account("Akun 3", "belum diisi", 0, false, false));
            accounts.add(new Account("Akun 4", "belum diisi", 0, false, false));
            saveAccounts();
            return;
        }
        for (String line : raw.split("\n")) {
            String[] p = line.split("\\|", -1);
            if (p.length >= 5) {
                int token = 0;
                try { token = Integer.parseInt(p[2]); } catch (Exception ignored) {}
                accounts.add(new Account(p[0], p[1], token,
                    "1".equals(p[3]), "1".equals(p[4])));
            }
        }
        if (accounts.isEmpty()) {
            accounts.add(new Account("Sutan", "akun utama", 100, true, true));
        }
    }

    private void saveAccounts() {
        StringBuilder sb = new StringBuilder();
        for (Account a : accounts) {
            sb.append(clean(a.name)).append('|')
              .append(clean(a.email)).append('|')
              .append(a.token).append('|')
              .append(a.active ? '1' : '0').append('|')
              .append(a.selected ? '1' : '0').append('\n');
        }
        prefs.edit().putString("accounts", sb.toString()).apply();
    }

    private String clean(String s) {
        return s == null ? "" : s.replace("|", " ").replace("\n", " ").trim();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private GradientDrawable gradient(int c1, int c2, int radius) {
        GradientDrawable g = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        g.setCornerRadius(dp(radius));
        return g;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(primary ? Color.WHITE : Color.WHITE);
        b.setBackground(primary ? gradient(accent(), accent2(), 14)
                                : rounded(Color.rgb(48, 54, 82), 14));
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        return b;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(rounded(cardBg(), 20));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(0, 0, 0, dp(12));
        c.setLayoutParams(lp);
        return c;
    }

    private EditText input(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(muted());
        e.setSingleLine(false);
        e.setPadding(dp(14), dp(10), dp(14), dp(10));
        e.setBackground(rounded(Color.rgb(18, 21, 38), 14));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(0, dp(6), 0, dp(6));
        e.setLayoutParams(lp);
        return e;
    }

    private void buildShell() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg());

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(16), dp(18), dp(10));
        TextView logo = text("◆", 28, accent(), true);
        header.addView(logo);
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setPadding(dp(10), 0, 0, 0);
        titleBox.addView(text("MUSENATIX", 22, Color.WHITE, true));
        titleBox.addView(text("Multi Account Manager", 12, muted(), false));
        header.addView(titleBox, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pro = text("PRO", 12, Color.WHITE, true);
        pro.setPadding(dp(10), dp(4), dp(10), dp(4));
        pro.setBackground(gradient(accent(), accent2(), 12));
        header.addView(pro);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(6), dp(16), dp(18));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setPadding(dp(8), dp(8), dp(8), dp(10));
        bottomNav.setBackgroundColor(limeTheme ? Color.rgb(12, 18, 12) : Color.rgb(18, 21, 40));
        String[] labels = {"👤\nAkun", "📊\nMonitor", "🔐\nSesi", "⚙️\nPengaturan"};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(labels[i]);
            b.setAllCaps(false);
            b.setTextSize(12);
            b.setOnClickListener(v -> showPage(idx));
            bottomNav.addView(b, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(bottomNav);
        setContentView(root);
        refreshNav();
    }

    private void refreshNav() {
        if (bottomNav == null) return;
        for (int i = 0; i < bottomNav.getChildCount(); i++) {
            Button b = (Button) bottomNav.getChildAt(i);
            boolean selected = i == page;
            b.setTextColor(selected ? Color.WHITE : muted());
            b.setBackground(selected ? gradient(accent(), accent2(), 16)
                                     : rounded(Color.TRANSPARENT, 16));
        }
    }

    private void showPage(int p) {
        page = p;
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        content.removeAllViews();
        refreshNav();
        if (p == 0) pageAccounts();
        else if (p == 1) pageMonitor();
        else if (p == 2) pageSessions();
        else pageSettings();
    }

    private void pageTitle(String title, String sub) {
        content.addView(text(title, 24, Color.WHITE, true));
        TextView s = text(sub, 13, muted(), false);
        s.setPadding(0, dp(2), 0, dp(14));
        content.addView(s);
    }

    private void pageAccounts() {
        pageTitle("Akun", accounts.size() + " slot akun tersimpan di HP ini");
        EditText searchBox = input("Cari akun…", search);
        searchBox.setSingleLine(true);
        content.addView(searchBox);
        Button searchBtn = button("Cari", false);
        searchBtn.setOnClickListener(v -> {
            search = searchBox.getText().toString().trim().toLowerCase(Locale.US);
            showPage(0);
        });
        content.addView(searchBtn);
        Button add = button("+ Tambah Akun", true);
        LinearLayout.LayoutParams addLp = matchWrap();
        addLp.setMargins(0, dp(10), 0, dp(14));
        add.setLayoutParams(addLp);
        add.setOnClickListener(v -> editAccount(-1));
        content.addView(add);

        for (int i = 0; i < accounts.size(); i++) {
            Account a = accounts.get(i);
            if (!search.isEmpty()
                    && !(a.name + " " + a.email).toLowerCase(Locale.US).contains(search)) {
                continue;
            }
            final int idx = i;
            LinearLayout c = card();
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView avatar = text(a.name.isEmpty() ? "?" : a.name.substring(0, 1).toUpperCase(Locale.US),
                20, Color.WHITE, true);
            avatar.setGravity(Gravity.CENTER);
            avatar.setBackground(gradient(accent(), accent2(), 24));
            row.addView(avatar, new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPadding(dp(12), 0, 0, 0);
            info.addView(text(a.name, 18, Color.WHITE, true));
            info.addView(text(a.email, 13, muted(), false));
            info.addView(text((a.active ? "● Aktif" : "○ Belum aktif")
                + "  •  Token " + a.token + "%", 13,
                a.active ? Color.rgb(74, 222, 128) : muted(), false));
            row.addView(info, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            c.addView(row);

            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgress(Math.max(0, Math.min(100, a.token)));
            LinearLayout.LayoutParams barLp = matchWrap();
            barLp.setMargins(0, dp(10), 0, dp(8));
            bar.setLayoutParams(barLp);
            c.addView(bar);

            CheckBox select = new CheckBox(this);
            select.setText("Pilih untuk Broadcast");
            select.setTextColor(Color.WHITE);
            select.setChecked(a.selected);
            select.setOnCheckedChangeListener((v, checked) -> {
                a.selected = checked;
                saveAccounts();
            });
            c.addView(select);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            Button open = button("Buka Muse", true);
            open.setOnClickListener(v -> openMuse(a));
            actions.addView(open, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button edit = button("Edit", false);
            edit.setOnClickListener(v -> editAccount(idx));
            actions.addView(edit, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button del = button("Hapus", false);
            del.setOnClickListener(v -> {
                accounts.remove(idx);
                saveAccounts();
                showPage(0);
            });
            actions.addView(del, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            c.addView(actions);
            content.addView(c);
        }
    }

    private void editAccount(int idx) {
        Account old = idx >= 0 ? accounts.get(idx) : null;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), 0);
        EditText name = input("Nama akun", old == null ? "" : old.name);
        name.setSingleLine(true);
        EditText email = input("Email / keterangan", old == null ? "" : old.email);
        email.setSingleLine(true);
        EditText token = input("Token terpakai % (0-100)",
            old == null ? "0" : String.valueOf(old.token));
        token.setSingleLine(true);
        token.setInputType(InputType.TYPE_CLASS_NUMBER);
        CheckBox active = new CheckBox(this);
        active.setText("Sesi aktif");
        active.setChecked(old != null && old.active);
        form.addView(name);
        form.addView(email);
        form.addView(token);
        form.addView(active);
        new AlertDialog.Builder(this)
            .setTitle(idx >= 0 ? "Edit Akun" : "Tambah Akun")
            .setView(form)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan", (d, w) -> {
                int t = 0;
                try { t = Integer.parseInt(token.getText().toString().trim()); }
                catch (Exception ignored) {}
                t = Math.max(0, Math.min(100, t));
                String n = name.getText().toString().trim();
                if (n.isEmpty()) n = "Akun";
                if (idx >= 0) {
                    Account a = accounts.get(idx);
                    a.name = n;
                    a.email = email.getText().toString().trim();
                    a.token = t;
                    a.active = active.isChecked();
                } else {
                    accounts.add(new Account(n, email.getText().toString().trim(),
                        t, active.isChecked(), false));
                }
                saveAccounts();
                showPage(page);
            })
            .show();
    }

    private void pageMonitor() {
        pageTitle("Monitor", "Pemakaian token yang dicatat manual");
        int total = 0;
        int activeCount = 0;
        for (Account a : accounts) {
            total += a.token;
            if (a.active) activeCount++;
        }
        int avg = accounts.isEmpty() ? 0 : total / accounts.size();
        LinearLayout summary = card();
        summary.setBackground(gradient(accent(), accent2(), 20));
        summary.addView(text("Rata-rata token terpakai", 14, Color.WHITE, false));
        summary.addView(text(avg + "%", 40, Color.WHITE, true));
        summary.addView(text(activeCount + " dari " + accounts.size() + " akun aktif",
            14, Color.WHITE, false));
        content.addView(summary);
        for (Account a : accounts) {
            LinearLayout c = card();
            c.addView(text(a.name, 17, Color.WHITE, true));
            c.addView(text(a.email + "  •  " + a.token + "%", 13, muted(), false));
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgress(Math.max(0, Math.min(100, a.token)));
            LinearLayout.LayoutParams lp = matchWrap();
            lp.setMargins(0, dp(10), 0, 0);
            bar.setLayoutParams(lp);
            c.addView(bar);
            content.addView(c);
        }
        Button refresh = button("Perbarui tampilan", true);
        refresh.setOnClickListener(v -> showPage(1));
        content.addView(refresh);
    }

    private void pageSessions() {
        pageTitle("Sesi", "Login dilakukan manual di halaman Muse");
        LinearLayout note = card();
        note.addView(text("Catatan sesi", 17, Color.WHITE, true));
        note.addView(text("Aplikasi ini tidak menyimpan cookie atau kata sandi. "
            + "Tiap slot punya sesi WebView sendiri, jadi beberapa akun bisa aktif bersamaan.",
            13, muted(), false));
        content.addView(note);
        for (int i = 0; i < accounts.size(); i++) {
            Account a = accounts.get(i);
            LinearLayout c = card();
            c.addView(text(a.name, 17, Color.WHITE, true));
            c.addView(text(a.active ? "● Sesi ditandai aktif" : "○ Belum login / belum aktif",
                13, a.active ? Color.rgb(74, 222, 128) : muted(), false));
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            Button open = button("Buka / Login", true);
            open.setOnClickListener(v -> openMuse(a));
            actions.addView(open, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button toggle = button(a.active ? "Tandai keluar" : "Tandai aktif", false);
            toggle.setOnClickListener(v -> {
                a.active = !a.active;
                saveAccounts();
                showPage(2);
            });
            actions.addView(toggle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            c.addView(actions);
            content.addView(c);
        }
    }

    private void pageSettings() {
        pageTitle("Pengaturan", "Tema, Muse Talk, dan Broadcast");
        LinearLayout theme = card();
        theme.addView(text("Tema", 18, Color.WHITE, true));
        theme.addView(text(limeTheme ? "Obsidian Lime" : "Aurora", 13, muted(), false));
        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        Button aurora = button("Aurora", !limeTheme);
        aurora.setOnClickListener(v -> setTheme(false));
        themeRow.addView(aurora, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button lime = button("Obsidian Lime", limeTheme);
        lime.setOnClickListener(v -> setTheme(true));
        themeRow.addView(lime, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        theme.addView(themeRow);
        content.addView(theme);

        LinearLayout talk = card();
        talk.addView(text("Muse Talk", 18, Color.WHITE, true));
        talk.addView(text("Ruang catatan lokal per divisi", 13, muted(), false));
        String[] divisions = {"Umum", "Konten", "Daget", "Drama", "Riset"};
        for (String division : divisions) {
            Button b = button(division, false);
            LinearLayout.LayoutParams lp = matchWrap();
            lp.setMargins(0, dp(6), 0, 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> openTalk(division));
            talk.addView(b);
        }
        content.addView(talk);

        LinearLayout broadcast = card();
        broadcast.addView(text("Broadcast", 18, Color.WHITE, true));
        StringBuilder selected = new StringBuilder();
        for (Account a : accounts) {
            if (a.selected) {
                if (selected.length() > 0) selected.append(", ");
                selected.append(a.name);
            }
        }
        broadcast.addView(text(selected.length() == 0
            ? "Belum ada akun dipilih"
            : "Terpilih: " + selected, 13, muted(), false));
        EditText message = input("Tulis pesan broadcast…",
            prefs.getString("broadcast", ""));
        message.setMinLines(3);
        broadcast.addView(message);
        Button copy = button("Salin pesan", true);
        copy.setOnClickListener(v -> {
            String msg = message.getText().toString();
            prefs.edit().putString("broadcast", msg).apply();
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("broadcast", msg));
            Toast.makeText(this, "Pesan disalin", Toast.LENGTH_SHORT).show();
        });
        broadcast.addView(copy);
        broadcast.addView(text("Tempel manual ke akun tujuan. Tidak ada pengiriman otomatis.",
            12, muted(), false));
        content.addView(broadcast);

        LinearLayout produk = card();
        String[][] products = {
            {"01  Relight", "Layanan relighting foto: ubah arah dan suasana cahaya foto jadi lebih dramatis.",
             "Buatkan caption promosi dan ide konten untuk produk Relight FNATIX ID."},
            {"02  Graduation", "Paket foto wisuda: edit dan poles foto kelulusan jadi siap cetak dan posting.",
             "Buatkan caption promosi dan ide konten untuk produk Graduation FNATIX ID."},
            {"03  Wedding", "Paket foto pernikahan: edit foto wedding jadi lebih elegan dan berkesan.",
             "Buatkan caption promosi dan ide konten untuk produk Wedding FNATIX ID."},
            {"04  Paket Bundle 3 in 1", "Bundle tiga layanan sekaligus dalam satu paket hemat.",
             "Buatkan caption promosi Paket Bundle 3 in 1 FNATIX ID, tekankan hematnya."},
            {"05  POP LAB", "Layanan POP LAB FNATIX ID.",
             "Buatkan caption promosi dan ide konten untuk POP LAB FNATIX ID."},
            {"06  Musenatix Pro — Rp49.000", "Aplikasi multiaccount Muse: kelola beberapa akun Muse dalam satu aplikasi, sesi tiap slot terpisah.",
             "Buatkan caption promosi Musenatix Pro Rp49.000, aplikasi multiaccount Muse."}};
        for (String[] item : products) {
            Button b = button(item[0], false);
            LinearLayout.LayoutParams lp = matchWrap();
            lp.setMargins(0, dp(6), 0, 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> openDetail(item[0], item[1], item[2]));
            produk.addView(b);
        }
        content.addView(produk);

        LinearLayout kerja = card();
        String[][] tasks = {
            {"01  Bikin aset promosi", "Muse membuat aset promosi: poster, banner, dan materi iklan produk.",
             "Bikinkan aset promosi untuk produk FNATIX ID. Tanya dulu produk dan gaya yang saya mau."},
            {"02  Bikin kartu before-after", "Muse menyusun kartu perbandingan sebelum-sesudah untuk bukti hasil edit.",
             "Bikinkan kartu before-after dari foto yang saya kirim, untuk promosi FNATIX ID."},
            {"03  Susun PDF panduan", "Muse menyusun panduan produk dalam PDF yang rapi dan siap dibagikan.",
             "Susunkan PDF panduan produk FNATIX ID. Tanya dulu produk dan isi panduannya."},
            {"04  Tulis caption dan materi posting", "Muse menulis caption dan materi posting untuk media sosial toko.",
             "Tuliskan caption dan materi posting untuk produk FNATIX ID. Tanya dulu produknya."},
            {"05  Bikin dashboard dan buku ROSE", "Muse membuat dashboard dan buku ROSE untuk administrasi toko.",
             "Bikinkan dashboard dan buku ROSE untuk toko saya. Tanya dulu data yang perlu dicatat."}};
        for (String[] item : tasks) {
            Button b = button(item[0], false);
            LinearLayout.LayoutParams lp = matchWrap();
            lp.setMargins(0, dp(6), 0, 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> openDetail(item[0], item[1], item[2]));
            kerja.addView(b);
        }
        kerja.addView(text("Produksi, promosi, sampai administrasi jalan lebih cepat.",
            13, muted(), false));
        content.addView(kerja);
    }

    private void openDetail(String title, String desc, String prompt) {
        content.removeAllViews();
        Button back = button("← Kembali", false);
        back.setOnClickListener(v -> showPage(3));
        content.addView(back);
        pageTitle(title, "");
        LinearLayout c = card();
        c.addView(text(desc, 15, Color.WHITE, false));
        c.addView(text("Prompt untuk Muse:", 13, muted(), false));
        c.addView(text(prompt, 14, Color.WHITE, false));
        Button copy = button("Salin prompt", false);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("prompt", prompt));
            Toast.makeText(this, "Prompt disalin", Toast.LENGTH_SHORT).show();
        });
        c.addView(copy);
        Button open = button("Salin prompt + Buka Muse", true);
        open.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("prompt", prompt));
            Toast.makeText(this, "Prompt disalin, tempel di Muse", Toast.LENGTH_LONG).show();
            Account target = null;
            for (Account a : accounts) if (a.selected) { target = a; break; }
            if (target == null && !accounts.isEmpty()) target = accounts.get(0);
            if (target != null) openMuse(target);
        });
        c.addView(open);
        content.addView(c);
    }

    private void setTheme(boolean lime) {
        limeTheme = lime;
        prefs.edit().putBoolean("lime", lime).apply();
        buildShell();
        showPage(3);
    }

    private void openTalk(String division) {
        content.removeAllViews();
        Button back = button("← Kembali", false);
        back.setOnClickListener(v -> showPage(3));
        content.addView(back);
        pageTitle("Muse Talk — " + division, "Catatan lokal, tidak terkirim ke mana pun");
        String key = "talk_" + division;
        String history = prefs.getString(key, "");
        LinearLayout c = card();
        c.addView(text(history == null || history.isEmpty()
            ? "Belum ada pesan."
            : history, 14, Color.WHITE, false));
        content.addView(c);
        EditText input = input("Tulis pesan…", "");
        content.addView(input);
        Button send = button("Tambah pesan", true);
        send.setOnClickListener(v -> {
            String msg = input.getText().toString().trim();
            if (msg.isEmpty()) return;
            String old = prefs.getString(key, "");
            String next = (old == null || old.isEmpty() ? "" : old + "\n")
                + "Sutan: " + msg;
            prefs.edit().putString(key, next).apply();
            openTalk(division);
        });
        content.addView(send);
    }

    private void openMuse(Account account) {
        int idx = Math.max(0, accounts.indexOf(account)) % 8;
        Class<?>[] slots = {SlotActivities.Slot0Activity.class, SlotActivities.Slot1Activity.class,
            SlotActivities.Slot2Activity.class, SlotActivities.Slot3Activity.class, SlotActivities.Slot4Activity.class,
            SlotActivities.Slot5Activity.class, SlotActivities.Slot6Activity.class, SlotActivities.Slot7Activity.class};
        android.content.Intent i = new android.content.Intent(this, slots[idx]);
        i.putExtra("name", account.name);
        startActivity(i);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else if (webView != null) {
            showPage(page);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}
