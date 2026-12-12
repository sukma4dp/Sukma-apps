package id.sutan.catatcuan;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    static final int BG = Color.parseColor("#F7F3E8");
    static final int INK = Color.parseColor("#14231D");
    static final int GREEN = Color.parseColor("#0B6B4F");
    static final int GREEN_DARK = Color.parseColor("#07402F");
    static final int GOLD = Color.parseColor("#F2B705");
    static final int CARD = Color.WHITE;
    static final int MUTED = Color.parseColor("#5B6B62");
    static final int RED = Color.parseColor("#B3261E");

    SharedPreferences prefs;
    LinearLayout root;
    TextView totalView, monthView, targetView, walletView;
    ProgressBar targetBar;
    LinearLayout historyBox;
    EditText amountInput, noteInput;
    Spinner typeSpinner, walletSpinner, categorySpinner;

    static class Tx {
        long time; String type; long amount; String wallet; String category; String note;
        Tx(long t, String ty, long a, String w, String c, String n) {
            time = t; type = ty; amount = a; wallet = w; category = c; note = n;
        }
        String pack() {
            return time + "|" + type + "|" + amount + "|" + wallet + "|" + category + "|" + note.replace("|", "/").replace("\n", " ");
        }
        static Tx unpack(String s) {
            String[] p = s.split("\\|", -1);
            if (p.length < 6) return null;
            try { return new Tx(Long.parseLong(p[0]), p[1], Long.parseLong(p[2]), p[3], p[4], p[5]); }
            catch (Exception e) { return null; }
        }
    }

    List<Tx> load() {
        List<Tx> out = new ArrayList<>();
        String raw = prefs.getString("tx", "");
        if (raw != null && !raw.isEmpty()) {
            for (String line : raw.split("\n")) {
                Tx t = Tx.unpack(line);
                if (t != null) out.add(t);
            }
        }
        return out;
    }

    void save(List<Tx> list) {
        StringBuilder sb = new StringBuilder();
        for (Tx t : list) { if (sb.length() > 0) sb.append("\n"); sb.append(t.pack()); }
        prefs.edit().putString("tx", sb.toString()).apply();
    }

    String rp(long v) {
        NumberFormat nf = NumberFormat.getInstance(new Locale("id", "ID"));
        return (v < 0 ? "-Rp" : "Rp") + nf.format(Math.abs(v));
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    LinearLayout card(int color) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(color, 18));
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(14));
        c.setLayoutParams(lp);
        return c;
    }

    Button button(String label, int bg, int fg) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(fg);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(round(bg, 14));
        b.setAllCaps(false);
        b.setMinHeight(dp(52));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(8), 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    Spinner spinner(String[] items) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items);
        s.setAdapter(ad);
        s.setBackground(round(Color.parseColor("#EEF3EE"), 12));
        s.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(54));
        lp.setMargins(0, dp(6), 0, dp(4));
        s.setLayoutParams(lp);
        return s;
    }

    EditText input(String hint, boolean number) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextColor(INK);
        e.setHintTextColor(MUTED);
        e.setTextSize(16);
        e.setBackground(round(Color.parseColor("#EEF3EE"), 12));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(6), 0, dp(4));
        e.setLayoutParams(lp);
        return e;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("catatcuan", MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(28));
        scroll.addView(root);
        setContentView(scroll);

        TextView brand = text("CatatCuan", 30, GREEN_DARK, true);
        root.addView(brand);
        TextView sub = text("Buku kas simpel buat daget, jualan, dan tabungan. Offline, tanpa login, tanpa PIN.", 14, MUTED, false);
        sub.setPadding(0, dp(2), 0, dp(16));
        root.addView(sub);

        LinearLayout hero = card(GREEN);
        hero.addView(text("TOTAL SALDO TERCATAT", 12, GOLD, true));
        totalView = text("Rp0", 34, Color.WHITE, true);
        hero.addView(totalView);
        monthView = text("", 14, Color.WHITE, false);
        hero.addView(monthView);
        root.addView(hero);

        LinearLayout targetCard = card(CARD);
        targetCard.addView(text("Target tabungan", 17, INK, true));
        targetView = text("", 14, MUTED, false);
        targetView.setPadding(0, dp(4), 0, dp(8));
        targetCard.addView(targetView);
        targetBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        targetBar.setMax(100);
        targetCard.addView(targetBar);
        Button setTarget = button("Atur target", Color.parseColor("#EEF3EE"), GREEN_DARK);
        setTarget.setOnClickListener(v -> askTarget());
        targetCard.addView(setTarget);
        root.addView(targetCard);

        LinearLayout form = card(CARD);
        form.addView(text("Catat transaksi", 17, INK, true));
        amountInput = input("Nominal, contoh 15000", true);
        form.addView(amountInput);

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        long[] quickVals = {5000, 10000, 20000, 50000};
        for (long q : quickVals) {
            Button qb = new Button(this);
            qb.setText((q / 1000) + "rb");
            qb.setTextColor(GREEN_DARK);
            qb.setBackground(round(Color.parseColor("#FFF3C4"), 12));
            qb.setAllCaps(false);
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, dp(44), 1);
            qlp.setMargins(dp(3), dp(4), dp(3), dp(4));
            qb.setLayoutParams(qlp);
            qb.setOnClickListener(v -> amountInput.setText(String.valueOf(q)));
            quick.addView(qb);
        }
        form.addView(quick);

        noteInput = input("Keterangan, contoh: daget DANA / jualan / beli pulsa", false);
        form.addView(noteInput);
        form.addView(text("Jenis", 13, MUTED, true));
        typeSpinner = spinner(new String[]{"Masuk", "Keluar"});
        form.addView(typeSpinner);
        form.addView(text("Dompet", 13, MUTED, true));
        walletSpinner = spinner(new String[]{"DANA", "GoPay", "ShopeePay", "Tunai", "Bank", "Lainnya"});
        form.addView(walletSpinner);
        form.addView(text("Kategori", 13, MUTED, true));
        categorySpinner = spinner(new String[]{"Daget / Saldo Kaget", "Jualan / Usaha", "Gaji / Kerja", "Tabungan", "Belanja", "Tagihan", "Lainnya"});
        form.addView(categorySpinner);

        Button saveBtn = button("Simpan catatan", GREEN, Color.WHITE);
        saveBtn.setOnClickListener(v -> addTx());
        form.addView(saveBtn);
        root.addView(form);

        LinearLayout walletCard = card(CARD);
        walletCard.addView(text("Rekap per dompet", 17, INK, true));
        walletView = text("", 15, INK, false);
        walletView.setPadding(0, dp(6), 0, 0);
        walletCard.addView(walletView);
        Button shareBtn = button("Bagikan rekap", GOLD, INK);
        shareBtn.setOnClickListener(v -> shareRecap());
        walletCard.addView(shareBtn);
        root.addView(walletCard);

        root.addView(text("Riwayat terakhir", 17, INK, true));
        historyBox = new LinearLayout(this);
        historyBox.setOrientation(LinearLayout.VERTICAL);
        historyBox.setPadding(0, dp(10), 0, 0);
        root.addView(historyBox);

        TextView foot = text("CatatCuan v1.0 • by Sukma4dp\nData hanya tersimpan di HP ini.", 12, MUTED, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(18), 0, 0);
        root.addView(foot);

        refresh();
    }

    void askTarget() {
        EditText e = input("Target, contoh 1000000", true);
        long cur = prefs.getLong("target", 0);
        if (cur > 0) e.setText(String.valueOf(cur));
        new AlertDialog.Builder(this)
            .setTitle("Target tabungan")
            .setView(e)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    long v = Long.parseLong(e.getText().toString().trim());
                    prefs.edit().putLong("target", v).apply();
                    refresh();
                } catch (Exception ex) {
                    Toast.makeText(this, "Nominal target belum benar", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    void addTx() {
        String a = amountInput.getText().toString().trim();
        if (a.isEmpty()) {
            Toast.makeText(this, "Isi nominal dulu", Toast.LENGTH_SHORT).show();
            return;
        }
        long amount;
        try { amount = Long.parseLong(a); } catch (Exception e) { amount = 0; }
        if (amount <= 0) {
            Toast.makeText(this, "Nominal harus lebih dari 0", Toast.LENGTH_SHORT).show();
            return;
        }
        String note = noteInput.getText().toString().trim();
        if (note.isEmpty()) note = categorySpinner.getSelectedItem().toString();
        List<Tx> list = load();
        list.add(0, new Tx(System.currentTimeMillis(),
            typeSpinner.getSelectedItem().toString(), amount,
            walletSpinner.getSelectedItem().toString(),
            categorySpinner.getSelectedItem().toString(), note));
        save(list);
        amountInput.setText("");
        noteInput.setText("");
        Toast.makeText(this, "Tercatat", Toast.LENGTH_SHORT).show();
        refresh();
    }

    String recapText() {
        List<Tx> list = load();
        long total = 0, inMonth = 0, outMonth = 0;
        Calendar now = Calendar.getInstance();
        Map<String, Long> perWallet = new LinkedHashMap<>();
        for (Tx t : list) {
            long signed = "Masuk".equals(t.type) ? t.amount : -t.amount;
            total += signed;
            perWallet.put(t.wallet, perWallet.getOrDefault(t.wallet, 0L) + signed);
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(t.time);
            if (c.get(Calendar.YEAR) == now.get(Calendar.YEAR) && c.get(Calendar.MONTH) == now.get(Calendar.MONTH)) {
                if ("Masuk".equals(t.type)) inMonth += t.amount; else outMonth += t.amount;
            }
        }
        String monthName = new SimpleDateFormat("MMMM yyyy", new Locale("id", "ID")).format(new Date());
        StringBuilder sb = new StringBuilder();
        sb.append("Rekap CatatCuan\n");
        sb.append("Total saldo tercatat: ").append(rp(total)).append("\n");
        sb.append(monthName).append(" — Masuk: ").append(rp(inMonth))
          .append(" • Keluar: ").append(rp(outMonth)).append("\n\nPer dompet:\n");
        if (perWallet.isEmpty()) sb.append("- Belum ada catatan\n");
        for (Map.Entry<String, Long> e : perWallet.entrySet()) {
            sb.append("- ").append(e.getKey()).append(": ").append(rp(e.getValue())).append("\n");
        }
        return sb.toString();
    }

    void shareRecap() {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, recapText());
        startActivity(Intent.createChooser(i, "Bagikan rekap"));
    }

    void refresh() {
        List<Tx> list = load();
        long total = 0, inMonth = 0, outMonth = 0;
        Calendar now = Calendar.getInstance();
        Map<String, Long> perWallet = new LinkedHashMap<>();
        for (Tx t : list) {
            long signed = "Masuk".equals(t.type) ? t.amount : -t.amount;
            total += signed;
            perWallet.put(t.wallet, perWallet.getOrDefault(t.wallet, 0L) + signed);
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(t.time);
            if (c.get(Calendar.YEAR) == now.get(Calendar.YEAR) && c.get(Calendar.MONTH) == now.get(Calendar.MONTH)) {
                if ("Masuk".equals(t.type)) inMonth += t.amount; else outMonth += t.amount;
            }
        }
        totalView.setText(rp(total));
        String monthName = new SimpleDateFormat("MMMM yyyy", new Locale("id", "ID")).format(new Date());
        monthView.setText(monthName + "  •  Masuk " + rp(inMonth) + "  •  Keluar " + rp(outMonth));

        long target = prefs.getLong("target", 0);
        if (target > 0) {
            long pct = Math.max(0, Math.min(100, total * 100 / target));
            targetBar.setProgress((int) pct);
            targetView.setText(rp(Math.max(0, total)) + " dari " + rp(target) + " (" + pct + "%)");
        } else {
            targetBar.setProgress(0);
            targetView.setText("Belum ada target. Atur target biar semangat nabungnya kelihatan.");
        }

        if (perWallet.isEmpty()) {
            walletView.setText("Belum ada catatan. Catat daget atau penjualan pertamamu di atas.");
        } else {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Long> e : perWallet.entrySet()) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(e.getKey()).append(": ").append(rp(e.getValue()));
            }
            walletView.setText(sb.toString());
        }

        historyBox.removeAllViews();
        if (list.isEmpty()) {
            historyBox.addView(text("Belum ada riwayat.", 14, MUTED, false));
            return;
        }
        SimpleDateFormat fmt = new SimpleDateFormat("dd MMM yyyy, HH:mm", new Locale("id", "ID"));
        int shown = 0;
        for (int idx = 0; idx < list.size() && shown < 50; idx++, shown++) {
            Tx t = list.get(idx);
            LinearLayout row = card(CARD);
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            TextView note = text(t.note, 15, INK, true);
            note.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            top.addView(note);
            boolean masuk = "Masuk".equals(t.type);
            top.addView(text((masuk ? "+" : "-") + rp(t.amount), 15, masuk ? GREEN : RED, true));
            row.addView(top);
            row.addView(text(t.wallet + " • " + t.category + " • " + fmt.format(new Date(t.time)), 12, MUTED, false));
            Button del = new Button(this);
            del.setText("Hapus");
            del.setTextColor(RED);
            del.setBackground(round(Color.parseColor("#FDECEA"), 10));
            del.setAllCaps(false);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, dp(40));
            dlp.setMargins(0, dp(8), 0, 0);
            del.setLayoutParams(dlp);
            final int removeIdx = idx;
            del.setOnClickListener(v -> {
                List<Tx> cur = load();
                if (removeIdx < cur.size()) {
                    cur.remove(removeIdx);
                    save(cur);
                    refresh();
                }
            });
            row.addView(del);
            historyBox.addView(row);
        }
    }
}
