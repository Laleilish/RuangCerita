# Ruang Cerita

Ruang Cerita adalah aplikasi Android untuk menulis cerita panjang per bab dengan asisten chat AI berbasis BYOK (Bring Your Own Key). Seluruh naskah, daftar bab, dan riwayat percakapan disimpan secara lokal di perangkat, sedangkan permintaan AI dikirim langsung dari perangkat ke provider pilihan pengguna.

## Fitur utama

- Pengelolaan cerita dan bab: buat cerita baru, tambah dan ubah judul bab, pindah antarbab lewat daftar bab, hapus cerita, serta simpan otomatis isi bab dan posisi kursor terakhir ke database SQLite lokal.
- Asisten cerita dalam proyek: satu ruang percakapan per cerita yang otomatis menyertakan cuplikan naskah di sekitar kursor pada bab aktif (hingga 600 karakter sebelum dan 600 karakter sesudah kursor) serta hingga 16 pesan terakhir sebagai konteks.
- Preset dan arahan asisten: pilih preset per cerita (`Default`, `Romansa`, atau `Komedi`) dan tambahkan instruksi khusus dari penulis.
- Penyisipan teks ke naskah: sisipkan seluruh balasan asisten atau kutipan teks yang dipilih langsung ke posisi kursor pada bab aktif, disertai aksi `Urungkan` pada snackbar.
- Dukungan multi-provider AI (BYOK): mendukung OpenAI, Claude (Anthropic), Google Gemini, dan provider kustom HTTPS yang kompatibel dengan format OpenAI Chat Completions. Profil setiap provider disimpan terpisah dan koneksi dapat diuji sebelum disimpan.
- Cadangan lokal (`.ruangcerita`): ekspor dan impor cerita dalam satu file `.ruangcerita` (format JSON tervalidasi dengan batas 1 MB per bagian teks dan 16 MB per file) yang mencakup semua bab, posisi kursor, riwayat chat, preset, dan instruksi asisten, lengkap dengan halaman pratinjau sebelum impor. Jika judul cerita sudah ada saat impor, salinan baru dibuat otomatis agar cerita lama tidak tertimpa.

## Privasi dan keamanan

- Data cerita, bab, dan riwayat percakapan disimpan secara lokal di perangkat (`ruang-cerita.db`) dengan `android:allowBackup="false"`.
- Konfigurasi provider dan API key dienkripsi menggunakan AES-256-GCM dengan kunci yang dikelola `AndroidKeyStore` dan disimpan di `noBackupFilesDir`.
- File cadangan `.ruangcerita` hanya berisi data cerita; API key tidak ikut diekspor.
- Komunikasi jaringan mewajibkan HTTPS (`android:usesCleartextTraffic="false"`), menonaktifkan pengalihan (redirect) HTTP, dan terhubung langsung dari perangkat ke endpoint provider tanpa server perantara.

## Teknologi yang digunakan

![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-BOM_2026.02.01-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Material 3](https://img.shields.io/badge/Material_3-UI-6750A4?style=for-the-badge&logo=materialdesign&logoColor=white)
![Android](https://img.shields.io/badge/Android-AGP_9.5.3-1B7F4B?style=for-the-badge&logo=android&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-9.6.0-02303A?style=for-the-badge&logo=gradle&logoColor=white)
![OkHttp](https://img.shields.io/badge/OkHttp-4.12.0-3E4348?style=for-the-badge&logo=square&logoColor=white)
![SQLite](https://img.shields.io/badge/SQLite-Local_DB-003B57?style=for-the-badge&logo=sqlite&logoColor=white)
![AndroidKeyStore](https://img.shields.io/badge/AndroidKeyStore-AES--256--GCM-174B38?style=for-the-badge&logo=android&logoColor=white)
![Lottie Compose](https://img.shields.io/badge/Lottie_Compose-6.7.1-0B6E5B?style=for-the-badge&logo=lottiefiles&logoColor=white)
![AndroidSVG](https://img.shields.io/badge/AndroidSVG-1.4-B85D00?style=for-the-badge&logo=svg&logoColor=white)
![Tipografi](https://img.shields.io/badge/Tipografi-Instrument_Sans_%26_Source_Serif_4-4285F4?style=for-the-badge&logo=googlefonts&logoColor=white)

## Prasyarat pengembangan

- Android Studio dengan dukungan Android Gradle Plugin `9.5.3` dan Android SDK 37
- Konfigurasi Android SDK: `minSdk` 29 (Android 10), `compileSdk` 37, `targetSdk` 37
- JDK 25 untuk Gradle Daemon (dikonfigurasi di `gradle/gradle-daemon-jvm.properties` dengan Foojay toolchain resolver) dengan target kompilasi Java 11

## Cara menjalankan proyek

1. Clone repositori ini:

   ```bash
   git clone <url-repositori>
   cd WriteAssistant
   ```

2. Buka folder proyek di Android Studio dan tunggu sinkronisasi Gradle selesai.
3. Jalankan aplikasi ke emulator atau perangkat Android 10 (API 29) ke atas.

Untuk membangun atau menguji lewat terminal:

- Windows:

  ```powershell
  .\gradlew.bat assembleDebug
  .\gradlew.bat testDebugUnitTest
  ```

- macOS / Linux:

  ```bash
  ./gradlew assembleDebug
  ./gradlew testDebugUnitTest
  ```

### Pengaturan koneksi AI di aplikasi

1. Buka menu **Pengaturan AI** dari halaman pustaka atau menu proyek.
2. Pilih provider (`OpenAI`, `Claude (Anthropic)`, `Google (Gemini)`, atau `Provider kustom`).
3. Masukkan ID model dan API key yang valid (untuk provider kustom, masukkan juga alamat dasar API berbasis HTTPS).
4. Tekan tombol uji koneksi untuk memastikan endpoint merespons, lalu simpan pengaturan.

## Struktur proyek

```text
.
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── assets/font-licenses/   # Lisensi SIL OFL untuk font yang dibundel
│   │   │   ├── java/com/ruangcerita/   # Kode sumber utama aplikasi (UI, store, chat, AI, backup)
│   │   │   └── res/                    # Resource Android, font, ikon SVG, dan animasi Lottie
│   │   ├── test/java/com/ruangcerita/  # Unit test JVM
│   │   └── androidTest/                # Instrumented test Android
│   └── build.gradle.kts
├── gradle/
│   ├── wrapper/                        # Gradle Wrapper (9.6.0)
│   ├── gradle-daemon-jvm.properties
│   └── libs.versions.toml
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

## Pengujian

- Unit test (`testDebugUnitTest`): mencakup `AiConnectionTest` (dengan OkHttp MockWebServer), `AiProfilesTest`, `StoryBackupTest`, dan `StoryChatTest`.
- Instrumented test (`connectedDebugAndroidTest`): mencakup `StoryStoreTest` untuk pengujian penyimpanan SQLite lokal.

## Atribusi font

Aplikasi ini membundel font Instrument Sans dan Source Serif 4 di bawah lisensi SIL Open Font License Version 1.1. Teks lengkap masing-masing lisensi tersedia di `app/src/main/assets/font-licenses/instrument-sans.txt` dan `app/src/main/assets/font-licenses/source-serif.txt`.
