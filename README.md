# Tango Video Compressor

Tango mengecilkan video di Android 10 atau lebih baru. Pilih video, tentukan ukuran, lalu ketuk **Mulai kompresi**. Video asli tetap tersimpan. Hasil MP4 masuk ke folder Tango di dalam Movies.

<p>
  <img src="docs/beranda.png" width="30%" alt="Beranda Tango">
  <img src="docs/editor.png" width="30%" alt="Editor dalam mode gelap">
  <img src="docs/preset.png" width="30%" alt="Daftar preset aplikasi">
</p>

## Menentukan ukuran

* **Persen** mengatur seberapa banyak ukuran dikurangi. Untuk video 80 MB, pengurangan 60% memberi batas 32 MB.
* **Aplikasi** memakai batas dari layanan yang dipilih. Jika video sudah muat, Tango memberi tahu sebelum kompresi.
* **Ukuran** menerima batas dalam MB, termasuk angka desimal.

Estimasi memperhitungkan durasi, suara dan ruang untuk struktur MP4. Tango menyediakan sedikit ruang cadangan. Jika hasil melebihi batas, Tango menghitung ulang bitrate dari ukuran hasil dan bitrate suara yang terukur. Tango mencoba hingga dua kali lagi. Pada pilihan **Otomatis**, resolusi juga bisa turun. Pilihan resolusi manual tetap dipertahankan saat menghitung ulang. Hanya hasil yang memenuhi batas yang disimpan. Jika target terlalu kecil, coba matikan suara atau naikkan batas.

Resolusi otomatis mengikuti anggaran bitrate. Preset 360p hingga 2160p memakai sisi pendek video dan mengikuti orientasi asli. Ukuran kustom memakai lebar dan tinggi genap. Tepi hitam menjaga proporsi gambar saat rasio berbeda. Resolusi yang didukung bergantung pada perangkat.

Jika perangkat gagal memproses gambar atau suara, Tango mencoba mode kompatibilitas satu kali. Mode ini mengutamakan codec perangkat lunak yang tersedia dan tetap membatasi ukuran audio AAC. Untuk video dengan bitrate rendah, Tango meminta bitrate video konstan jika perangkat mendukungnya. Jika file sulit dibaca langsung, Tango mencoba membuat salinan sementara di perangkat. Salinan dibersihkan setelah ekspor atau pembatalan.

## Batas unggahan

| Tujuan | Batas |
| --- | ---: |
| [Discord gratis](https://support.discord.com/hc/en-us/articles/25444343291031-File-Attachments-FAQ) | 20 MB |
| [Discord Nitro Basic](https://support.discord.com/hc/hi-in/articles/25444343291031-File-Attachments-FAQ) | 50 MB |
| [Discord Nitro](https://support.discord.com/hc/hi-in/articles/25444343291031-File-Attachments-FAQ) | 500 MB |
| [Gmail pribadi](https://support.google.com/mail/answer/6584?hl=id) | 25 MB |
| [Messenger](https://about.fb.com/news/2024/04/hd-photos-shared-albums-and-more-on-messenger/) | 100 MB |
| [Facebook Reels untuk iklan](https://business-auth.facebook.com/business/ads-guide/update/video/facebook-facebook-reels?locale=en_GB) | 4 GB |
| [Telegram](https://telegram.org/blog/700-million-and-premium) | 2 GB |
| [Telegram Premium](https://telegram.org/blog/700-million-and-premium) | 4 GB |

Diperiksa pada 29 Desember 2026. Satu MB dihitung sebagai satu juta byte. Gmail menghitung semua lampiran dalam satu pesan. Di Messenger dan Telegram, pilih pengiriman sebagai file. Batas dapat berbeda menurut akun dan jenis unggahan. Preset hanya menyesuaikan ukuran file. Persyaratan lain seperti durasi dan rasio gambar tetap berlaku.

## Riwayat dan tampilan

Riwayat menyimpan 50 hasil terakhir di perangkat. Ketuk salah satu untuk memutar atau membagikannya. Membersihkan riwayat tidak menghapus video. Tema awal menggunakan mode terang dan palet Grafit. Palet Baja, Batu dan Kabut bisa dipakai dalam mode terang maupun gelap. Perpindahan tab dan pilihan ukuran mengikuti pengaturan animasi Android.

## Pembaruan

Saat Tango dibuka dengan koneksi internet, aplikasi memeriksa rilis stabil terbaru di GitHub. Izinkan notifikasi Android untuk menerima pemberitahuan. Ketuk pemberitahuan untuk membuka halaman rilis dan mengunduh APK. Pemasangan dilakukan dengan persetujuan pengguna. Video tidak dikirim ke GitHub.

## Menjalankan proyek

Gunakan JDK 17 dan Android SDK 35. Buka proyek di Android Studio atau jalankan perintah berikut dari direktori utama.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

APK uji tersedia di `app/build/outputs/apk/debug/app-debug.apk`. Pengujian antarmuka berjalan dengan Robolectric. Uji ekspor juga pada perangkat Android dengan video potret, lanskap, video tanpa suara dan target yang lebih kecil dari sumber. Periksa ukuran hasil, pemutaran, pembatalan dan progres saat aplikasi berada di latar belakang.

Untuk menerbitkan versi baru, naikkan `versionCode` dan `versionName` di `app/build.gradle`. Buat APK rilis dengan kunci penandatanganan yang sama untuk setiap versi. Lampirkan APK ke GitHub Releases dengan tag seperti `v1.0.2` yang sesuai dengan versi aplikasi. Jangan simpan kunci di repositori.

## Menguji kompresi di Android

Gunakan emulator khusus pengujian dengan Android 10 atau lebih baru, ADB dan FFmpeg. Perintah ini membuat klip pendek dengan suara, memasang APK uji dan memeriksa hasil kompresi. Pengujian membuat entri riwayat pada instalasi uji.

```sh
./gradlew installDebug installDebugAndroidTest
adb shell run-as id.ramdan.tango mkdir -p cache
clip=$(mktemp --suffix=.mp4)
ffmpeg -y -f lavfi -i testsrc2=size=320x240:rate=16 -f lavfi -i sine=frequency=500:sample_rate=44100 -t 2.5 -c:v libx264 -crf 13 -preset ultrafast -c:a aac -b:a 128k "$clip"
adb shell -T "run-as id.ramdan.tango sh -c 'cat >cache/test.mp4'" < "$clip"
rm "$clip"
adb shell am instrument -w id.ramdan.tango.test/id.ramdan.tango.ExportCheck
adb shell am instrument -w -e compat true -e mute true -e side 144 id.ramdan.tango.test/id.ramdan.tango.ExportCheck
```

Hasil yang lulus memuat ukuran awal dan akhir, dimensi, durasi, status suara dan mode kompatibilitas. Pengujian kedua langsung memilih jalur cadangan. Salinan hasil terakhir dapat diambil dengan `adb exec-out run-as id.ramdan.tango cat cache/checked.mp4 > checked.mp4`.

Untuk menguji preset Discord, buat video sekitar 28 MB dengan suara stereo 192 kbps. Periksa apakah hasilnya memuat suara dan durasi penuh dengan ukuran paling banyak 20 juta byte.

```sh
clip=$(mktemp --suffix=.mp4)
ffmpeg -y -f lavfi -i testsrc2=size=640x360:rate=9775000/364344 -f lavfi -i sine=frequency=500:sample_rate=44100 -t 364.344 -c:v libx264 -preset ultrafast -b:v 420k -minrate 420k -maxrate 420k -bufsize 840k -x264-params nal-hrd=cbr:force-cfr=1 -ac 2 -c:a aac -b:a 192k "$clip"
adb shell -T "run-as id.ramdan.tango sh -c 'cat >cache/test.mp4'" < "$clip"
rm "$clip"
adb shell am instrument -w -e preset discord -e compat true id.ramdan.tango.test/id.ramdan.tango.ExportCheck
adb exec-out run-as id.ramdan.tango cat cache/checked.mp4 > discord.mp4
ffprobe -v error -show_entries format=duration,size:stream=codec_name,bit_rate discord.mp4
```
