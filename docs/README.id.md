# Galaxy Service Panel

[日本語](../README.md) · [English](../README.en.md) · [한국어](README.ko.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md) · [Русский](README.ru.md) · [Português (Brasil)](README.pt-BR.md) · [**Bahasa Indonesia**](README.id.md) · [Türkçe](README.tr.md) · [Español](README.es.md)

Galaxy Service Panel adalah modul Vector yang membuat Samsung Service Mode lebih mudah dibaca. Untuk membuka Service Mode, ketik `*#0011#` pada papan tombol aplikasi Telepon Samsung.

## Persyaratan

- Perangkat Galaxy dengan Android 15–17 (`arm64-v8a`, `minSdk = 35`, `targetSdk = 37`)
- Vector yang mendukung libxposed API 102

Telah diuji pada Galaxy S26 Ultra dengan Android 17. Modul hanya menerapkan pemformatan saat tata letak Service Mode beserta kelas dan metode yang dibutuhkan cocok; layar yang tidak didukung tetap menggunakan tampilan bawaan.

## Pemasangan dan penggunaan

1. Pasang APK rilis bertanda tangan dari [OneUI Mods Manager](https://github.com/OneUI-Mods/OneUIModsManager) atau [Releases](https://github.com/OneUI-Mods/galaxy-service-panel/releases).
2. Di Vector, aktifkan Galaxy Service Panel dan pilih **Service mode RIL** sebagai targetnya.
3. Muat modul ke dalam proses telepon setelah pemasangan dan setiap pembaruan. Saat Service Mode ditutup dan modul sedang siaga, hot reload Vector juga didukung.
4. Ketik `*#0011#` pada papan tombol aplikasi Telepon Samsung.

Service Mode berbagi proses dengan fungsi telepon. Jika proses perlu dimuat ulang, lakukan saat gangguan singkat pada panggilan atau konektivitas tidak menjadi masalah.

## Tampilan Service Mode

- Nilai diagnostik dikelompokkan ke dalam SIM dan koneksi, LTE (4G), serta NR (5G), dengan pembungkusan baris mengikuti lebar layar dan ukuran teks.
- Tab **Teks asli** menampilkan nomor baris dan teks aslinya; tekan lama baris lalu pilih **Salin** untuk menyalin teks tersebut.
- Tindakan menu bawaan dan pembaruan diagnostik langsung tetap berfungsi normal.

### Kompatibilitas string

Modul mempertahankan spasi tak terputus dan karakter serupa agar baris tidak hilang dan teks tetap utuh.

## Tampilan dan pengaturan

Pengaturan Galaxy Service Panel mendukung tema terang/gelap Material 3 dan seluruh 10 bahasa. Anda dapat mengganti bahasa kapan saja dari menu **Bahasa** pada bilah alat.

- **Tampilan** — mengaktifkan/menonaktifkan pemformatan, mengatur ukuran teks (12–20 sp), dan mengganti warna dinamis (Material You) pada perangkat yang mendukung; jika nonaktif atau tidak didukung, tema biru standar digunakan.
- **Pratinjau** — memeriksa tata letak menggunakan data contoh.
- **Tentang** — melihat status modul dan membuka **Lisensi sumber terbuka** dalam layar penuh untuk mencari dan menyalin teks lisensi.

## Bahasa yang didukung

Aplikasi ini mendukung semua 10 bahasa berikut:

- 日本語 / English / 한국어 / 简体中文 / 繁體中文 / Русский / Português (Brasil) / Bahasa Indonesia / Türkçe / Español

Anda dapat mengganti bahasa melalui **pemilih bahasa dalam aplikasi** di menu bilah alat (semua 10 bahasa + Bahasa sistem) maupun melalui pengaturan Android 13+ di **Pengaturan → Aplikasi → Bahasa aplikasi** (`android:localeConfig`).

## Buka kunci pertama setelah boot

Inisialisasi yang bergantung pada pengaturan atau cache hasil pencarian menunggu hingga perangkat dibuka kuncinya pertama kali setelah boot. Modul mendengarkan event buka kunci Android tanpa polling atau layanan latar belakang; mengunci layar kembali tidak mengulang inisialisasi serta tetap menjaga penghematan daya dan keamanan saat layar mati.

## Perlindungan crash

Kesalahan pemformatan langsung mengembalikan tampilan bawaan. Perlindungan crash bersama (`PhoneGuard`, didukung oleh `xposed-runtime-kit`) otomatis menonaktifkan pemformatan setelah **tiga crash dalam dua menit** saat layar terformat sedang tampil, tanpa menghitung ANR latar belakang yang tidak terkait, pemuatan ulang manual, atau keluar karena sebab tidak diketahui.

Perlindungan otomatis direset ketika versi modul, versi aplikasi target, atau `Build.FINGERPRINT` OS berubah. Anda juga dapat mengaktifkannya lagi secara manual lewat **Hapus perlindungan dan aktifkan** di tab **Tentang**.

Untuk menjaga thread utama tetap responsif, `PhoneGuard` menjalankan penulisan disk dan pemeriksaan status pada thread latar belakang khusus. Modul juga menggunakan `InlineDeoptimizer` bersama untuk menghindari hook terlewat akibat inlining metode ART.

## Kompatibilitas setelah pembaruan

Setelah memperbarui aplikasi target, buka Galaxy Service Panel sekali, tunggu persiapan selesai, lalu buka kembali Service Mode. Tidak diperlukan aplikasi OneUI Mods lainnya.

Hasil penemuan DexKit disimpan dalam cache privat per generasi (modul, aplikasi target, OS, dan parameter kompatibilitas lainnya) lalu digunakan kembali tanpa pemindaian ulang selama generasi tetap sama. Fitur tanpa kecocokan unik akan dilewati; kompatibilitas dengan semua pembaruan OS atau aplikasi tidak dijamin.

## Batasan

Modul hanya mengubah tampilan. Pengaturan modem, frekuensi, pengaturan SIM, dan interval penyegaran diagnostik tidak diubah. Nilai diagnostik tidak disimpan atau dikirim, dan proses telepon maupun perangkat tidak pernah dimulai ulang secara otomatis.

## Optimasi APK rilis

Build rilis menggunakan R8 untuk menyusutkan kode DEX dan sumber daya, serta hanya menyertakan pustaka asli `arm64-v8a` dan sumber daya 10 bahasa yang didukung. Hal ini mengurangi ukuran APK dan penggunaan memori DEX residen di proses telepon.

## Pengembangan dan lisensi

Lihat [panduan pengembang (Jepang)](development.md) dan [lingkungan build](build-environment.md) untuk instruksi build, arsitektur, dan verifikasi. Laporkan masalah di [Issues](https://github.com/OneUI-Mods/galaxy-service-panel/issues) dengan menyertakan model perangkat, versi OS dan aplikasi target, serta langkah reproduksi.

Lihat [LICENSE](../LICENSE) untuk lisensi modul dan pemberitahuan pihak ketiga di dalam aplikasi atau bundel untuk dependensi. Ini bukan aplikasi resmi Samsung.

[Katalog aplikasi OneUI Mods](https://github.com/OneUI-Mods)

## Dukung pengembangan

Jika proyek ini bermanfaat bagi Anda, Anda bisa mendukung pengembangannya melalui [GitHub Sponsors](https://github.com/sponsors/ryuya0124).

[![Dukung pengembangan](https://img.shields.io/badge/Sponsor-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/ryuya0124)
