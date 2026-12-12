# Sukma Switcher — by sukma4dp

Aplikasi Android untuk memakai banyak akun Muse (muse.ai) dalam satu HP:
tiap akun punya sesi login terpisah sendiri, jadi pindah akun cukup satu ketukan
tanpa login ulang. Tampilan yang dibuka adalah tampilan desktop muse.ai asli.

Dikembangkan dari **Muse Switcher v1.7.5** oleh fallahibagaskara
(upstream lucaisgrowing), lisensi MIT — lihat file `LICENSE` dan
`UPSTREAM-README.md`. Aplikasi ini bukan aplikasi resmi Meta.

## Fitur

- Multi akun Muse, sesi terisolasi per akun (profil WebView terpisah).
- Dashboard kuota: kuota gratis dan token tambahan tiap akun, akun dengan
  kuota terbanyak ditonjolkan.
- Group chat: satu prompt ke beberapa akun sekaligus, jawaban berdampingan,
  @mention, peran, review, dan relay A2A.
- Tambah akun dengan login langsung di aplikasi, atau impor cookie.
- Backup cookie polos (JSON): ekspor/impor semua akun, format sama dengan
  aplikasi Mac/iOS Muse Switcher.
- Bahasa Indonesia untuk tampilan utama.

## Cara pasang

1. Salin `SukmaSwitcher-v1.0.0.apk` ke HP Android (Android 8.0 ke atas).
2. Buka file APK-nya. Android akan meminta izin "pasang dari sumber ini"
   sekali — izinkan untuk file manager/browser yang dipakai.
3. Play Protect mungkin memperingatkan pengembang tidak dikenal; itu normal
   untuk APK di luar Play Store.
4. Pastikan **Android System WebView** terbaru (perbarui di Play Store).
   Sesi terpisah per akun bergantung padanya; bila WebView terlalu lama,
   aplikasi menampilkan layar peringatan dan tidak mencampur login.
5. Buka aplikasi, ketuk **+**, beri nama akun, lalu masuk ke muse.ai sekali.
   Ulangi untuk akun berikutnya.

Package: `id.sukma4dp.switcher` — bisa terpasang berdampingan dengan
Muse Switcher asli. Versi ini ditandatangani kunci debug, jadi update
berikutnya harus memakai kunci yang sama agar bisa pasang menimpa.

## Peringatan cookie (penting)

- **File backup cookie = loginmu.** Siapa pun yang memegang file itu bisa
  masuk ke akun Muse-mu tanpa kata sandi. Jangan kirim ke siapa pun, jangan
  unggah ke website/chat, simpan hanya di tempat yang kamu kendalikan, dan
  hapus salinan yang tidak perlu.
- Aplikasi ini hanya menghubungi muse.ai dan layanan login resminya
  (Google/Meta). Tidak ada cek update otomatis, tidak ada telemetri, dan
  cookie/data akun tidak dikirim ke mana pun.
- Login tetap manual olehmu di halaman resmi; aplikasi tidak melewati
  captcha/OTP dan tidak mengharvest cookie akun orang lain.

## Kredit

- Muse Switcher oleh fallahibagaskara, upstream lucaisgrowing — lisensi MIT
  (file `LICENSE` dipertahankan apa adanya).
- Versi Sukma Switcher ini: rebrand, bahasa Indonesia, ikon, dan penyesuaian
  oleh sukma4dp.

## Fitur tambahan Sukma Switcher

1. **Kunci aplikasi PIN + sidik jari** — aktifkan di kartu **Keamanan** di
   dashboard. PIN 4-8 angka disimpan sebagai hash PBKDF2 dengan salt (bukan
   PIN polos). Aplikasi terkunci saat dibuka dan setelah 1 menit di
   background; sidik jari bisa dipakai bila perangkat mendukung dan bisa
   dimatikan terpisah. Lupa PIN = kunci tidak bisa dibuka dari aplikasi
   (hapus data aplikasi untuk reset, akun harus login ulang).
2. **Backup terenkripsi (.sukmabackup)** — pilihan utama di menu Backup:
   AES-256-GCM dengan kunci turunan password PBKDF2 (120.000 iterasi).
   Impor meminta password; password salah ditolak. Backup polos JSON tetap
   tersedia untuk kompatibilitas Mac/iOS, dengan peringatan keras.
3. **Kuota Terbaik + peringatan kuota** — tombol ⚡ Kuota Terbaik di dashboard
   membuka akun dengan sisa kuota terbanyak. Notifikasi lokal muncul saat
   kuota akun terdeteksi tinggal ≤5% dan saat waktu reset mingguan tiba
   (bila muse.ai memberikan waktu reset). Tidak ada polling tambahan:
   peringatan memakai data kuota yang sudah dibaca aplikasi.
4. **Lanjut di akun lain (handoff)** — tombol ⇄ di bar akun: tulis ringkasan
   konteks atau ambil teks yang terlihat, pilih akun tujuan. Teks disalin ke
   clipboard dan dicoba dimasukkan ke composer akun tujuan; bila tidak bisa,
   tempel manual dari clipboard. Kamu selalu memeriksa dan mengirim sendiri.
