# Riwayat Pembaruan (Changelog) TOPCER P2TL

## v2.3.20261209 (Build 5)
- **Sinkronisasi Turso Otomatis Saat Install Pertama**: Perbaikan alur bootstrap awal, pemeriksaan skema 1-kali kirim, serta retry otomatis di latar belakang sehingga setiap perangkat baru langsung tersinkron ke database Turso.
- **Loading Database Turso Jauh Lebih Cepat**: Pengunduhan paralel berbasis keyset partition dan penghematan I/O CSV awal membuat pemuatan 40.000+ data TO saat install APK jauh lebih cepat dan halus di HP low-end.
- **Versi Aplikasi Dinamis di Judul**: Judul aplikasi (launcher, bar atas, login, dan dasbor) kini otomatis menampilkan versi aplikasi aktif (`TOPCER v2.3`).

## v2.2.20261208 (Build 4)
- **Perbaikan Sinkronisasi & Upload Otomatis Turso Multi-Device**: Setiap input pelanggan baru, edit data, koreksi GPS, foto lokasi, dan hasil pemeriksaan kini disimpan aman ke antrean sinkronisasi lokal, langsung diunggah otomatis ke Turso SQL (dengan retry & timestamp server agar bebas selisih jam antar-HP), serta otomatis dilanjutkan saat jaringan kembali aktif atau aplikasi dibuka.
- **Update Otomatis GitHub & Changelog Indonesia**: Aplikasi kini memeriksa rilis terbaru dari GitHub secara otomatis, mengirim notifikasi pembaruan ke pengguna, serta menampilkan catatan perubahan (changelog) dalam Bahasa Indonesia.
- **Informasi EPM Lengkap di Data TO & Peta**: Kartu Data TO, pratinjau Peta, dan detail pelanggan sekarang menampilkan Tanggal Upload TO, Data Terakhir Diperiksa sesuai database, serta keterangan `"data diambil dari EPM"`.
- **Sinkronisasi Turso Berkelanjutan**: Database pelanggan di aplikasi otomatis diperbarui saat aplikasi dibuka kembali, saat berpindah jaringan, maupun saat ada perubahan di server SQL Turso.

## v2.1.20261202 (Build 3)
- **Filter Radius GPS 100 Meter di Peta**: Peta langsung memusatkan ke lokasi petugas dan menampilkan pelanggan TO terdekat dalam radius 100 meter dengan opsi "Lihat Semua TO".
- **Ekspor & Bagikan Laporan Lengkap**: File CSV hasil pemeriksaan dan fitur bagikan laporan kini menyertakan total keseluruhan TO, total sudah diperiksa, dan rincian kriteria pemeriksaan.
- **Performa Halus di HP Low-End**: Optimasi sinkronisasi delta Turso, chat tanpa delay dengan lampiran hingga 10 MB, serta koreksi tagging GPS dan foto kamera berstamp.
