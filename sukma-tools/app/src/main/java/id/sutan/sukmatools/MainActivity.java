package id.sutan.sukmatools;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.NumberFormat;
import java.util.Locale;

public class MainActivity extends Activity {
    static final int BG = Color.parseColor("#F7F3E8");
    static final int INK = Color.parseColor("#14231D");
    static final int GREEN = Color.parseColor("#0B6B4F");
    static final int DARK = Color.parseColor("#07402F");
    static final int GOLD = Color.parseColor("#F2B705");
    static final int MUTED = Color.parseColor("#5B6B62");
    LinearLayout root;
    String mode;

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    GradientDrawable round(int c, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(r)); return g; }
    String rp(double v) { return "Rp" + NumberFormat.getInstance(new Locale("id","ID")).format(Math.round(v)); }
    String num(double v) {
        if (v == Math.floor(v)) return NumberFormat.getInstance(new Locale("id","ID")).format((long) v);
        return String.format(new Locale("id","ID"), "%,.2f", v);
    }
    double parse(EditText e) {
        try { return Double.parseDouble(e.getText().toString().trim().replace(".", "").replace(",", ".")); }
        catch (Exception ex) { return 0; }
    }
    // For decimal fields (height, weight, conversion) dots are decimals, not thousand separators.
    double parseDec(EditText e) {
        try { return Double.parseDouble(e.getText().toString().trim().replace(",", ".")); }
        catch (Exception ex) { return 0; }
    }

    TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
    }
    LinearLayout card() {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(Color.WHITE, 18)); c.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0,0,0,dp(14));
        c.setLayoutParams(lp); return c;
    }
    EditText input(LinearLayout parent, String label, String hint, boolean decimal) {
        parent.addView(text(label, 13, MUTED, true));
        EditText e = new EditText(this); e.setHint(hint); e.setTextColor(INK); e.setHintTextColor(MUTED); e.setTextSize(16);
        e.setBackground(round(Color.parseColor("#EEF3EE"), 12)); e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setInputType(InputType.TYPE_CLASS_NUMBER | (decimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, dp(6), 0, dp(10));
        e.setLayoutParams(lp); parent.addView(e); return e;
    }
    EditText inputText(LinearLayout parent, String label, String hint) {
        parent.addView(text(label, 13, MUTED, true));
        EditText e = new EditText(this); e.setHint(hint); e.setTextColor(INK); e.setHintTextColor(MUTED); e.setTextSize(16);
        e.setBackground(round(Color.parseColor("#EEF3EE"), 12)); e.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, dp(6), 0, dp(10));
        e.setLayoutParams(lp); parent.addView(e); return e;
    }
    Spinner spinner(LinearLayout parent, String label, String[] items) {
        parent.addView(text(label, 13, MUTED, true));
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        s.setBackground(round(Color.parseColor("#EEF3EE"), 12)); s.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(54)); lp.setMargins(0, dp(6), 0, dp(10));
        s.setLayoutParams(lp); parent.addView(s); return s;
    }
    Button button(LinearLayout parent, String label, int bg, int fg) {
        Button b = new Button(this); b.setText(label); b.setTextColor(fg); b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD); b.setBackground(round(bg, 14)); b.setAllCaps(false); b.setMinHeight(dp(52));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, dp(8), 0, 0);
        b.setLayoutParams(lp); parent.addView(b); return b;
    }
    TextView result(LinearLayout parent) {
        TextView t = text("", 16, INK, false); t.setPadding(0, dp(14), 0, 0); parent.addView(t); return t;
    }
    void header(String title, String sub) {
        root.addView(text(title, 30, DARK, true));
        TextView s = text(sub, 14, MUTED, false); s.setPadding(0, dp(2), 0, dp(16)); root.addView(s);
    }
    void footer() {
        if (!"hub".equals(mode)) {
            Button back = button(root, "Lihat semua aplikasi Sukma4dp", Color.parseColor("#EEF3EE"), DARK);
            back.setOnClickListener(v -> show("hub"));
        }
        TextView f = text("Developer: sukma4dp\nOffline, tanpa login, tanpa iklan.", 12, MUTED, false);
        f.setGravity(Gravity.CENTER); f.setPadding(0, dp(18), 0, 0); root.addView(f);
    }
    void share(String txt) {
        Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, txt);
        startActivity(Intent.createChooser(i, "Bagikan"));
    }
    void copy(String txt) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("SukmaTools", txt));
        Toast.makeText(this, "Tersalin", Toast.LENGTH_SHORT).show();
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this); scroll.setBackgroundColor(BG);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(28));
        scroll.addView(root); setContentView(scroll);
        show(BuildConfig.MODE);
    }

    void show(String m) {
        mode = m; root.removeAllViews();
        switch (m) {
            case "hitungjual": hitungJual(); break;
            case "bagitagihan": bagiTagihan(); break;
            case "captionjualan": captionJualan(); break;
            case "sehatku": sehatKu(); break;
            case "konversiku": konversiKu(); break;
            case "targetku": targetKu(); break;
            default: hub(); break;
        }
        footer();
    }

    void hub() {
        header("SukmaTools", "Kumpulan aplikasi simpel buatan sukma4dp. Pilih alatnya:");
        String[][] apps = {
            {"hitungjual", "HitungJual", "Margin, diskon & harga jual buat UMKM"},
            {"bagitagihan", "BagiTagihan", "Patungan makan tanpa ribet"},
            {"captionjualan", "CaptionJualan", "Caption & hashtag jualan siap salin"},
            {"sehatku", "SehatKu", "BMI, kebutuhan air & kalori kasar"},
            {"konversiku", "KonversiKu", "Panjang, berat, suhu & kurs manual"},
            {"targetku", "TargetKu", "Hitung tabungan harian menuju target"},
        };
        for (String[] a : apps) {
            LinearLayout c = card();
            c.addView(text(a[1], 19, INK, true));
            c.addView(text(a[2], 14, MUTED, false));
            Button btn = button(c, "Buka " + a[1], GREEN, Color.WHITE);
            final String target = a[0];
            btn.setOnClickListener(v -> show(target));
            root.addView(c);
        }
        LinearLayout c = card();
        c.addView(text("CatatCuan", 19, INK, true));
        c.addView(text("Buku kas daget & jualan, rekap per dompet, target tabungan. Aplikasi terpisah dari paket Sukma4dp.", 14, MUTED, false));
        root.addView(c);
    }

    void hitungJual() {
        header("HitungJual", "Hitung harga jual, untung, dan diskon buat jualanmu.");
        LinearLayout c = card();
        EditText modal = input(c, "Modal / harga beli (Rp)", "contoh 20000", false);
        EditText margin = input(c, "Target untung (%)", "contoh 30", true);
        EditText diskon = input(c, "Diskon promo (%) — boleh kosong", "contoh 10", true);
        TextView r = result(c);
        Button b = button(c, "Hitung harga jual", GREEN, Color.WHITE);
        b.setOnClickListener(v -> {
            double m = parse(modal), mg = parseDec(margin), d = parseDec(diskon);
            if (m <= 0) { r.setText("Isi modal dulu ya."); return; }
            double harga = m * (1 + mg / 100);
            double setelah = harga * (1 - d / 100);
            r.setText("Harga jual: " + rp(harga) + "\nUntung per pcs: " + rp(harga - m)
                + (d > 0 ? "\nSetelah diskon " + num(d) + "%: " + rp(setelah) + "\nUntung setelah diskon: " + rp(setelah - m) : "")
                + "\n\nTips: bulatkan harga ke angka cantik, misal " + rp(Math.ceil(harga / 1000) * 1000 - 100) + ".");
        });
        root.addView(c);
    }

    void bagiTagihan() {
        header("BagiTagihan", "Patungan makan, kos, atau jalan-jalan jadi adil.");
        LinearLayout c = card();
        EditText total = input(c, "Total tagihan (Rp)", "contoh 185000", false);
        EditText orang = input(c, "Jumlah orang", "contoh 4", false);
        EditText tip = input(c, "Tip / pajak tambahan (%) — boleh kosong", "contoh 10", true);
        TextView r = result(c);
        Button b = button(c, "Hitung patungan", GREEN, Color.WHITE);
        final String[] last = {""};
        b.setOnClickListener(v -> {
            double t = parse(total), o = parse(orang), tp = parseDec(tip);
            if (t <= 0 || o <= 0) { r.setText("Isi total dan jumlah orang dulu ya."); return; }
            double grand = t * (1 + tp / 100);
            last[0] = "Patungan kita:\nTotal " + rp(grand) + " dibagi " + (int) o + " orang\nPer orang: " + rp(grand / o) + "\n— dihitung pakai BagiTagihan by sukma4dp";
            r.setText(last[0]);
        });
        Button s = button(c, "Bagikan hasil", GOLD, INK);
        s.setOnClickListener(v -> { if (!last[0].isEmpty()) share(last[0]); else Toast.makeText(this, "Hitung dulu ya", Toast.LENGTH_SHORT).show(); });
        root.addView(c);
    }

    void captionJualan() {
        header("CaptionJualan", "Caption jualan siap salin buat WA, FB, IG, dan Threads.");
        LinearLayout c = card();
        EditText produk = inputText(c, "Nama produk", "contoh: Keripik Singkong Balado 250g");
        EditText harga = input(c, "Harga (Rp)", "contoh 15000", false);
        EditText keunggulan = inputText(c, "Keunggulan utama", "contoh: renyah, bumbu medok, tanpa pengawet");
        Spinner gaya = spinner(c, "Gaya caption", new String[]{"Santai", "Promo / diskon", "Elegan"});
        TextView r = result(c);
        final String[] last = {""};
        Button b = button(c, "Buat caption", GREEN, Color.WHITE);
        b.setOnClickListener(v -> {
            String p = produk.getText().toString().trim();
            if (p.isEmpty()) { r.setText("Isi nama produk dulu ya."); return; }
            String h = rp(parse(harga));
            String k = keunggulan.getText().toString().trim();
            String tag = "#" + p.replaceAll("[^A-Za-z0-9 ]", "").replace(" ", "") + " #JualanOnline #UMKMIndonesia #PromoHariIni";
            String g = gaya.getSelectedItem().toString();
            if (g.startsWith("Promo")) {
                last[0] = "🔥 PROMO HARI INI 🔥\n" + p + " cuma " + h + "!\n" + (k.isEmpty() ? "" : k + ".\n") + "Stok terbatas, siapa cepat dia dapat. DM/WA sekarang ya!\n\n" + tag;
            } else if (g.startsWith("Elegan")) {
                last[0] = p + "\n" + (k.isEmpty() ? "Kualitas terjaga di setiap detailnya." : k + ".") + "\nHarga: " + h + "\nPesan melalui DM. Terima kasih sudah mendukung usaha lokal.\n\n" + tag;
            } else {
                last[0] = "Halo kak! 👋\nAda " + p + " nih, harganya " + h + " aja.\n" + (k.isEmpty() ? "" : k + ", dijamin nagih!\n") + "Yang mau order langsung DM/WA ya, ditunggu 🙏\n\n" + tag;
            }
            r.setText(last[0]);
        });
        Button cp = button(c, "Salin caption", GOLD, INK);
        cp.setOnClickListener(v -> { if (!last[0].isEmpty()) copy(last[0]); else Toast.makeText(this, "Buat caption dulu ya", Toast.LENGTH_SHORT).show(); });
        root.addView(c);
    }

    void sehatKu() {
        header("SehatKu", "Cek BMI, kebutuhan air, dan kalori kasar harian.");
        LinearLayout c = card();
        EditText berat = input(c, "Berat badan (kg)", "contoh 65", true);
        EditText tinggi = input(c, "Tinggi badan (cm)", "contoh 165", true);
        EditText umur = input(c, "Umur (tahun)", "contoh 30", false);
        Spinner jk = spinner(c, "Jenis kelamin", new String[]{"Laki-laki", "Perempuan"});
        TextView r = result(c);
        Button b = button(c, "Hitung", GREEN, Color.WHITE);
        b.setOnClickListener(v -> {
            double w = parseDec(berat), h = parseDec(tinggi), age = parse(umur);
            if (w <= 0 || h <= 0) { r.setText("Isi berat dan tinggi dulu ya."); return; }
            double bmi = w / Math.pow(h / 100, 2);
            String kat = bmi < 18.5 ? "kurang berat" : bmi < 25 ? "normal" : bmi < 30 ? "kelebihan berat" : "obesitas";
            double air = w * 35;
            boolean male = jk.getSelectedItemPosition() == 0;
            double bmr = male ? 10*w + 6.25*h - 5*age + 5 : 10*w + 6.25*h - 5*age - 161;
            r.setText("BMI: " + String.format(new Locale("id","ID"), "%.1f", bmi) + " (" + kat + ")"
                + "\nKebutuhan air: sekitar " + num(air) + " ml/hari (" + String.format(new Locale("id","ID"), "%.1f", air/1000) + " liter)"
                + (age > 0 ? "\nKalori dasar (BMR): sekitar " + num(bmr) + " kkal/hari" : "")
                + "\n\nIni perkiraan umum, bukan pengganti saran dokter.");
        });
        root.addView(c);
    }

    void konversiKu() {
        header("KonversiKu", "Konversi satuan sehari-hari, cepat dan offline.");
        LinearLayout c = card();
        EditText nilai = input(c, "Nilai", "contoh 10", true);
        Spinner jenis = spinner(c, "Konversi", new String[]{
            "Kilometer → Meter", "Meter → Kilometer", "Kilogram → Gram", "Gram → Kilogram",
            "Liter → Mililiter", "Celcius → Fahrenheit", "Fahrenheit → Celcius",
            "Inci → Cm", "Cm → Inci", "Mil → Kilometer"});
        TextView r = result(c);
        Button b = button(c, "Konversi", GREEN, Color.WHITE);
        b.setOnClickListener(v -> {
            double x = parseDec(nilai);
            String j = jenis.getSelectedItem().toString();
            double y; String satuan;
            switch (jenis.getSelectedItemPosition()) {
                case 0: y = x * 1000; satuan = "meter"; break;
                case 1: y = x / 1000; satuan = "km"; break;
                case 2: y = x * 1000; satuan = "gram"; break;
                case 3: y = x / 1000; satuan = "kg"; break;
                case 4: y = x * 1000; satuan = "ml"; break;
                case 5: y = x * 9 / 5 + 32; satuan = "°F"; break;
                case 6: y = (x - 32) * 5 / 9; satuan = "°C"; break;
                case 7: y = x * 2.54; satuan = "cm"; break;
                case 8: y = x / 2.54; satuan = "inci"; break;
                default: y = x * 1.60934; satuan = "km"; break;
            }
            r.setText(num(x) + "  (" + j + ")\n= " + num(y) + " " + satuan);
        });
        root.addView(c);

        LinearLayout c2 = card();
        c2.addView(text("Kurs manual", 17, INK, true));
        EditText usd = input(c2, "Jumlah USD", "contoh 10", true);
        EditText kurs = input(c2, "Kurs 1 USD (Rp)", "contoh 16000", false);
        TextView r2 = result(c2);
        Button b2 = button(c2, "Hitung rupiah", GREEN, Color.WHITE);
        b2.setOnClickListener(v -> r2.setText(num(parseDec(usd)) + " USD = " + rp(parseDec(usd) * parse(kurs))));
        root.addView(c2);
    }

    void targetKu() {
        header("TargetKu", "Mau beli apa? Hitung nabung hariannya.");
        LinearLayout c = card();
        EditText target = input(c, "Target tabungan (Rp)", "contoh 1000000", false);
        EditText sudah = input(c, "Sudah terkumpul (Rp) — boleh kosong", "contoh 200000", false);
        EditText hari = input(c, "Dalam berapa hari?", "contoh 60", false);
        TextView r = result(c);
        final String[] last = {""};
        Button b = button(c, "Hitung tabungan harian", GREEN, Color.WHITE);
        b.setOnClickListener(v -> {
            double t = parse(target), s = parse(sudah), d = parse(hari);
            if (t <= 0 || d <= 0) { r.setText("Isi target dan jumlah hari dulu ya."); return; }
            double sisa = Math.max(0, t - s);
            last[0] = "Target: " + rp(t) + "\nSudah terkumpul: " + rp(s) + "\nSisa: " + rp(sisa)
                + "\n\nNabung per hari: " + rp(sisa / d)
                + "\nPer minggu: " + rp(sisa / d * 7)
                + "\nPer bulan: " + rp(sisa / d * 30)
                + "\n\nKecil tapi rutin, target pasti kekejar. Semangat!";
            r.setText(last[0]);
        });
        Button s2 = button(c, "Bagikan rencana", GOLD, INK);
        s2.setOnClickListener(v -> { if (!last[0].isEmpty()) share(last[0]); else Toast.makeText(this, "Hitung dulu ya", Toast.LENGTH_SHORT).show(); });
        root.addView(c);
    }
}
