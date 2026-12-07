# ExamBro — Browser Ujian Android (anti-curang)

Browser ujian untuk CBT sekolah (Garuda CBT, Moodle, dll).

## Lapisan proteksi
| Ancaman | Perlindungan |
|---|---|
| Screenshot, rekam layar, Circle to Search, asisten layar | `FLAG_SECURE`, thumbnail recent apps dimatikan |
| Overlay / floating app (AI melayang) | `setHideOverlayWindows` (Android 12+), `filterTouchesWhenObscured` |
| Plugin/app AI pembaca layar | Isi layar disembunyikan dari aksesibilitas; layanan aksesibilitas non-sistem aktif = pemeriksaan gagal dan tercatat |
| Salin / tempel / seleksi teks / "Tanya AI" | JS hardening di tiap halaman, toolbar seleksi dimatikan, clipboard dikosongkan tiap 1,5 detik |
| Keyboard cerdas / autofill | autocomplete/autocorrect/spellcheck dimatikan, autofill dan content capture dikecualikan |
| Buka app/situs lain | Navigasi dikunci ke 1 host, screen pinning, tombol Back dinonaktifkan |
| Split screen / notifikasi / recent apps | Deteksi kehilangan fokus dan multi-window, peringatan dan hitung pelanggaran |
| Layar kedua / screen cast | Deteksi display eksternal |
| VPN / USB debugging / Developer options | Diperiksa sebelum dan saat ujian |
| Root / emulator | Diblokir sebelum ujian |
| Pelanggaran berulang | Setelah batas tercapai, ujian dikunci dan hanya pengawas (PIN) yang bisa membuka |
| Tidak ada bukti | Log ke server (opsional): nama, device, jenis pelanggaran, waktu |

Pemeriksaan keamanan awal bisa dilewati hanya dengan PIN pengawas.

## Log ke server
Isi "URL log" di Pengaturan. Aplikasi mengirim HTTP POST (form) dengan field:
`device, student, type, detail, count, time`.
Jenis `type`: START, INFO, FOCUS, SECURITY, BLOCKED_URL, LOCKED, UNLOCK, EXIT.

Contoh penerima sederhana (PHP):
```php
<?php
$line = date('c') . ' ' . json_encode($_POST, JSON_UNESCAPED_UNICODE) . PHP_EOL;
file_put_contents(__DIR__ . '/exambro.log', $line, FILE_APPEND);
```

## Mode kunci penuh (sangat disarankan): Device Owner
Tanpa Device Owner, siswa masih bisa melepas screen pinning dengan menahan Back + Overview dan memakai tombol daya untuk memanggil asisten. Dengan Device Owner, kunci penuh tanpa tombol sistem, screenshot diblokir level sistem, dan tidak ada konfirmasi.

Pada HP yang baru atau habis factory reset (belum ada akun Google), hubungkan USB debugging lalu:
```
adb shell dpm set-device-owner id.sch.exambro/.AdminReceiver
```
Untuk melepas: Pengaturan > ... atau factory reset (Device Owner tidak bisa di-uninstall biasa).

## Cara build
1. Buka folder ini di Android Studio (JDK 17), tunggu Gradle sync.
2. Build > Build APK(s) lalu install ke HP siswa.
3. Buka aplikasi, isi URL ujian, PIN pengawas, URL log (opsional), batas pelanggaran.

## Batasan yang jujur
- Tidak ada aplikasi yang bisa mencegah siswa memotret layar dengan HP/kamera lain atau bertanya pada orang lain. Itu harus ditangani pengawasan ruang dan pengaturan soal (acak soal dan opsi, batas waktu, soal analitis).
- Fitur aksesibilitas disembunyikan, sehingga siswa pengguna TalkBack tidak bisa memakai aplikasi ini. Gunakan "Lewati (pengawas)" untuk kasus tersebut.
- Upload file dari dalam halaman ujian belum didukung.
