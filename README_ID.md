<p align="center">
  <img src="docs/pictures/icon.png" alt="FuruGit" width="128">
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-blue.svg"></a>
  <img alt="Platform: Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84.svg">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-1.9.22-7F52FF.svg">
  <img alt="JGit" src="https://img.shields.io/badge/JGit-5.13-F05032.svg">
  <a href="https://github.com/Fueeru26/FuruGit/releases"><img alt="Release" src="https://img.shields.io/github/v/release/Fueeru26/FuruGit?include_prereleases"></a>
  <a href="https://github.com/Fueeru26/FuruGit/actions/workflows/build.yml"><img alt="Build" src="https://github.com/Fueeru26/FuruGit/actions/workflows/build.yml/badge.svg"></a>
  <a href="https://github.com/Fueeru26/FuruGit/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/Fueeru26/FuruGit/total"></a>
</p>

# FuruGit

[English](README.md) | **Bahasa Indonesia**

**FuruGit** adalah klien Git untuk Android yang menjalankan perintah Git lewat **tombol, bukan mengetik command**. Clone, stage, commit, branch, merge, stash, pull, push, lihat riwayat, dan selesaikan konflik, semuanya di HP, langsung pada repository di penyimpananmu. Aplikasi memakai [JGit](https://www.eclipse.org/jgit/), jadi semuanya berjalan di perangkat tanpa server perantara.

Antarmuka tersedia dalam **bahasa Indonesia dan Inggris** (mengikuti bahasa sistem secara bawaan), dengan tema terang dan gelap bergaya Blue Blossom yang sama dengan FuruArc.

> **Catatan**
> FuruGit mengubah file di repository-mu. Setiap tombol yang menjalankan aksi meminta konfirmasi dulu, tetapi aksi seperti *Buang perubahan* dan *Reset HARD* tidak bisa dibatalkan.

## Isi

- [Fitur](#fitur)
- [Pengaturan](#pengaturan)
- [Masuk ke GitHub](#masuk-ke-github)
- [Instalasi](#instalasi)
- [Membangun dari source](#membangun-dari-source)
- [Struktur proyek](#struktur-proyek)
- [Dokumentasi](#dokumentasi)
- [Berkontribusi](#berkontribusi)
- [Lisensi](#lisensi)
- [Kredit](#kredit)

## Fitur

| Tab | Fungsi |
| --- | --- |
| **Repositori** | Clone dari GitHub, Init repository baru, buka folder repository yang sudah ada (lewat path asli, mis. `/storage/emulated/0/FuruArc/Github/FuruArc`), pilih repository aktif. |
| **Perubahan** | Status, Stage terpilih / Stage semua, Unstage, Buang perubahan terpilih, diff berwarna, Commit (dengan tombol **Pesan terakhir**), **Commit & Push** (stage, commit, cek remote, push), penyelesaian konflik (Milik saya / Milik remote / Edit manual), Batalkan merge. |
| **Kelola** | Daftar menu (judul dan keterangan) yang masing-masing membuka halamannya sendiri. Titik merah menandai menu yang perlu diperhatikan. **Statistik Repo** (bintang, fork, bar bahasa, kontributor teratas, grafik commit 26 minggu, traffic 14 hari, serta jumlah commit / branch / tag lokal dan ukuran `.git`), **Penjelajah Repo** (jelajah repository di GitHub per branch atau tag; urutkan, cari juga di subfolder, detail, riwayat commit, pratinjau teks / gambar / audio / video, edit dan hapus file serta buat file baru sebagai commit, unduh file atau ZIP repo, buka / salin / bagikan tautan; tanpa salin, potong, atau tempel karena GitHub tidak punya; butuh token dengan izin *Contents* baca dan tulis), **Pengelola File** (baris ikon: naik, penyimpanan, repo aktif, urutkan, cari; panel urutkan dan cari terbuka di bawah ikon; salin, potong, tempel, hapus, ganti nama; detail dengan SHA-256; folder atau file teks baru; kompres dan ekstrak ZIP; bagikan; pratinjau dan editor teks 50 baris per halaman dengan pencarian kata dan tombol "<" ">"; pratinjau gambar, audio, dan video; file ZIP dan RAR terbuka seperti folder yang bisa dijelajahi, dipratinjau, disalin, atau diekstrak isinya tanpa mengekstrak semuanya (Potong dan Hapus butuh ZIP); favorit dan terbaru (ikon bintang), ganti nama massal, penganalisis penyimpanan (folder dan berkas terbesar), **Blame** untuk file di repo aktif, dan item yang dihapus masuk **Tempat Sampah** (tombol di bagian bawah) yang bisa memulihkannya dan mengosongkan diri setelah 30 hari; butuh izin *Akses semua file*), **Pengelola Rilis** (daftar, buat, ubah, publikasikan draf, dan hapus rilis GitHub; unduh, unggah, dan hapus aset), **Pengelola Workflow** (workflow di GitHub: jalankan dengan input `workflow_dispatch` di branch mana pun, aktifkan / nonaktifkan, riwayat run, lihat atau edit YAML sebagai commit), **Pengelola Artefak dan Cache** (artefak GitHub Actions: unduh, hapus, hapus yang kedaluwarsa; cache: pemakaian, hapus satu atau semua), **Secrets & Variabel** (secrets Actions repository, dienkripsi di HP sebelum dikirim dan tidak bisa dibaca lagi, serta variabel), **Sinkronisasi** (Fetch, Pull merge atau rebase, Push aman yang selalu fetch dulu dan tidak pernah memaksa, kelola remote; titik bila ada commit menunggu di-push atau di-pull), **Branch** (branch lokal dan remote; buat, pindah, merge, hapus; titik saat ada merge belum selesai), **Stash** (ringkasan, stash dan stash cepat, apply, pop, drop, hapus semua; titik selama ada stash), **Pengelola PR** (lihat, buat, merge, tutup / buka kembali, dan komentari pull request; **review** dengan file yang berubah, diff-nya, dan Approve / Minta perubahan / Komentar; atur label, assignee, dan milestone; titik bila ada PR terbuka), **Riwayat Commit** (log, Cherry-pick, Revert, Reset soft / mixed / HARD, Tag, salin hash; **Amend**, **Undo commit**, dan **Squash** commit terakhir), **Bandingkan** (diff dua branch, tag, atau commit sejak bercabang, dengan daftar commit dan diff tiap file, lalu buat PR dari hasilnya), **Reflog & Pemulihan** (riwayat posisi HEAD atau branch: buat branch dari commit yang hilang, reset ke sana, cherry-pick), **Masalah** (lihat, buat, komentari, tutup / buka kembali issue; label, assignee, dan milestone; titik bila ada issue terbuka) dan **Ignore & Atribut** (ubah `.gitignore` / `.gitattributes`, tambah pola atau templat, lepas file yang ter-track tetapi ter-ignore; titik bila belum ada `.gitignore`). Pengelola PR dan Masalah butuh token GitHub dengan izin *Pull requests* / *Issues* baca dan tulis. |
| **Aksi** | Run GitHub Actions repo aktif (filter branch / tag), jalankan ulang, buka, hapus run (juga massal), unduh artefak dan log, lihat log, instal APK dari artefak, dan **Jalankan Aksi** untuk memindai `.github/workflows` lalu menjalankan ulang job yang dicentang (mis. debug-apk, unit-tests) tanpa commit baru. |

### Kelola run

Tab **Aksi** adalah konsol GitHub Actions mini. Daftar run repository aktif dibaca langsung dari GitHub, jadi run atau workflow yang kamu hapus di GitHub ikut hilang dari daftar. Semua fitur di bawah jalan dari HP, tanpa commit atau push baru.

- **Jalankan workflow**: halaman *Jalankan Aksi* memindai `.github/workflows`, menampilkan setiap workflow dan job dengan kotak centang, lalu menjalankan ulang job yang dicentang dari run terakhir. Bila workflow punya `workflow_dispatch`, kamu juga bisa memulai run baru dan mengisi input-nya (centang, dropdown, atau kolom teks) pada branch yang sedang aktif.
- **Mulai ulang run**: jalankan ulang seluruh run yang sudah selesai, atau hanya satu job di dalamnya.
- **Hentikan run**: batalkan run yang antre atau sedang berjalan. Menu run hanya menampilkan yang sesuai: run yang berjalan mendapat *Batalkan run*, run yang selesai mendapat *Jalankan ulang* dan *Hapus*.
- **Pantau progres**: run yang berjalan diberi lencana "Berjalan", daftar menyegarkan diri tiap 8 detik, dan toast memberi tahu saat run selesai. Daftar bisa difilter menurut **branch**, **tag**, atau **status** (berjalan, berhasil, gagal, dibatalkan).
- **Lihat log run**: setiap job berupa kartu yang bisa dibuka / ditutup berisi log lengkap, 50 baris per halaman dengan navigasi halaman. Error berwarna merah, warning kuning, judul langkah tebal, dan kode warna ANSI dihapus. Kamu bisa **mencari** di semua job (cocok berikutnya / sebelumnya langsung menuju job dan halaman yang tepat dan menyorot barisnya), lompat ke **error pertama**, **menyalin** satu halaman, atau **membagikan** log job sebagai file teks.
- **Unduh log run**: simpan log tiap job sebagai file `.log` di folder output (centang job yang diinginkan).
- **Unduh artefak**: centang artefak sebuah run lalu unduh dengan jendela progres. *Proses di Latar Belakang* menutup jendela sementara unduhan tetap jalan, dan notifikasi menampilkan progres serta hasilnya.
- **Ekstrak otomatis**: bila *Ekstrak Artefak Otomatis* menyala, setiap artefak `.zip` diekstrak ke folder bernama artefak dan file `.zip` dihapus.
- **Instal APK langsung dari artefak**: bila artefak yang diunduh berisi APK, tombol **Instal APK** langsung membuka installer sistem (bila ada beberapa APK, kamu memilih salah satu). Bisa dari folder hasil ekstrak maupun dari `.zip` aslinya.
- **Hapus run**: hapus satu run, atau **Hapus massal** run gagal, run lebih lama dari 7 atau 30 hari, atau semua run yang sudah selesai. FuruGit menampilkan jumlah yang cocok dan meminta konfirmasi lebih dulu.
- **Buka di GitHub**: buka halaman run di browser.
- **Notifikasi**: bila *Aktifkan Notifikasi* menyala, notifikasi memberi tahu saat run selesai, bahkan setelah kamu keluar dari tab Aksi (diperiksa tiap 15 detik selama ada run aktif, dan berhenti bila Android mematikan aplikasi).

Pintasan izin ada di **Pengaturan > Pengaturan Aplikasi > Pengaturan Izin** (*Izin akses semua file* dan *Izin pasang aplikasi* membuka halaman izin Android yang sesuai). Pengaturan unduhan ada di **Pengaturan > Pengaturan Aplikasi > Pengaturan Unduhan**: folder output (wajib diatur sebelum unduhan pertama), *Aktifkan Notifikasi*, dan *Ekstrak Artefak Otomatis*.

### Fitur lainnya

- **Commit & Push satu tombol**: stage, commit, cek remote, lalu push. Commit juga punya tombol **Pesan terakhir**.
- **Penyelesaian konflik**: pilih Milik saya, Milik remote, atau edit manual, atau batalkan merge.
- **Akun per host Git**: masuk dengan Personal Access Token atau OAuth Device Flow (satu akun per host, mis. github.com); token disimpan terenkripsi dengan Android Keystore.
- **Bekerja di folder asli**: repository dibuka lewat path aslinya (tanpa salinan), jadi aplikasi lain seperti editor dan AndroidIDE melihat file yang sama.
- **Pembaruan bawaan** (sama seperti FuruArc): aplikasi memeriksa rilis repository ini saat dibuka; versi baru memunculkan jendela pembaruan berisi catatan rilis, jendela unduh APK di dalam aplikasi, dan *Install aplikasi*. Titik merah di ikon gear dan di kotak *Periksa Pembaruan* menandai adanya versi baru.
- **Ekspor / Impor Data Aplikasi**: simpan pengaturan, daftar repository, dan akun GitHub ke satu file berpassword (AES-256-GCM) lalu pulihkan setelah aplikasi dipasang ulang (*Pengaturan Aplikasi > Pengaturan Data*).
- **Log Aktivitas dan laporan masalah**: setiap operasi dicatat, dan kamu bisa mengirim laporan masalah lewat email beserta log terakhir.
- **Layar crash**: bila aplikasi crash, error disimpan dan ditampilkan di layar supaya bisa disalin dan dilaporkan.
- **Tema terang dan gelap, bahasa Indonesia dan Inggris**, dengan tampilan Blue Blossom: kartu kaca, efek tekan berpegas, kartu muncul bertahap, dan transisi layar.

Perintah Git dan tombolnya:

| Perintah | Di FuruGit |
| --- | --- |
| `git init` / `git clone` | Repositori > Init / Clone |
| `git status` / `git diff` | Tab Perubahan, ketuk file untuk melihat diff |
| `git add` / `git restore --staged` | Perubahan > Stage terpilih, Stage semua / tekan lama file yang di-stage |
| `git commit` | Perubahan > Commit |
| `git add` + `commit` + `push` | Perubahan > Commit & Push |
| `git branch` / `git switch` / `git merge` | Tab Kelola › Branch |
| `git stash` | Tab Kelola › Stash |
| `git fetch` / `pull` / `push` / `remote` | Tab Kelola › Sinkronisasi |
| `git log` / `reset` / `revert` / `cherry-pick` / `tag` | Tab Kelola › Riwayat Commit |
| Pull request / issue | Tab Kelola › Pengelola PR / Masalah |
| `.gitignore` / `.gitattributes` | Tab Kelola › Ignore & Atribut |

**Konfirmasi sebelum setiap aksi.** Tombol yang mengeksekusi sesuatu (stage, commit, commit & push, fetch, pull, push, pindah branch, apply / pop stash, reset, push atau hapus tag, selesaikan konflik, init, simpan identitas, login GitHub) membuka jendela konfirmasi lebih dulu.

**Aman sejak rancangan.** Push selalu fetch dulu dan menolak bila remote lebih baru; tidak ada push paksa. Di penyimpanan bersama, `core.filemode` dan `core.symlinks` dimatikan otomatis agar file tidak terlihat berubah semuanya.

## Pengaturan

Ketuk ikon gear di bilah atas.

- **Pengaturan Github**: izin penyimpanan, identitas Git (nama dan email untuk commit), akun dan autentikasi.
- **Pengaturan Aplikasi**: mode tema (Ikuti Sistem, Terang, Gelap) dan bahasa (Ikuti Sistem, Inggris, Indonesia). *Ikuti Sistem* memakai bahasa Indonesia bila bahasa perangkat Indonesia, selain itu Inggris.
- **Log Aktivitas**: operasi yang pernah dijalankan; bisa disalin atau dibersihkan.
- **Panduan**: apa itu Git, perintahnya, cara kerja aplikasi, menyelesaikan konflik, dan pemecahan masalah.
- **Periksa Pembaruan**: menampilkan hasil pemeriksaan terbaru, catatan rilis, mengunduh APK di jendela tersendiri, dan membuka installer sistem.
- **Tentang**: pengembang, kontak, donasi, lapor masalah lewat email, dan Tentang Aplikasi.

## Masuk ke GitHub

- **Personal Access Token (PAT)**: Pengaturan > Pengaturan Github > Tambah Personal Access Token. Untuk token fine-grained beri repo izin *Contents: Read and write* dan *Metadata: Read*. Token disimpan terenkripsi dengan Android Keystore.
- **OAuth Device Flow**: buat GitHub App atau OAuth App milikmu sendiri, aktifkan **Device Flow**, isi *Client ID*-nya di aplikasi, lalu login dengan kode yang tampil. Jangan pernah memasukkan client secret ke aplikasi.

Repository publik bisa di-fetch dan di-pull tanpa akun; push dan repository private butuh akun.

## Instalasi

Unduh APK terbaru dari halaman [Releases](https://github.com/Fueeru26/FuruGit/releases) lalu pasang. Butuh **Android 8.0 (API 26)** atau lebih baru. Setiap rilis mencantumkan checksum SHA-256 APK (dan melampirkan `SHA256SUMS.txt`) untuk memeriksa unduhan. Saat pertama dibuka, beri izin **Akses semua file** agar FuruGit bisa membuka folder repository.

## Membangun dari source

Kebutuhan: JDK 17 dan Android SDK (platform 34). Gradle wrapper sudah disertakan.

```bash
git clone https://github.com/Fueeru26/FuruGit.git
cd FuruGit
./gradlew assembleDebug
```

APK debug ada di `app/build/outputs/apk/debug/`. Folder ini juga bisa dibuka di AndroidIDE atau Android Studio.

| Komponen | Versi |
| --- | --- |
| Android Gradle Plugin | 8.2.2 |
| Gradle | 8.2 |
| Kotlin | 1.9.22 |
| Mesin Git | JGit 5.13.3 |
| UI | View + Material Components 1.11 |
| compileSdk / targetSdk / minSdk | 34 / 34 / 26 |

> **Tanda tangan**
> Tidak ada keystore atau password di repository ini. Build debug tidak perlu tanda tangan. Untuk rilis bertanda tangan, sediakan keystore sendiri lewat variabel lingkungan `ANDROID_KEYSTORE_FILE`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, dan `ANDROID_KEY_PASSWORD`, atau lewat `keystore.properties` yang tidak di-commit di root proyek (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Tanpa itu `assembleRelease` menghasilkan APK tanpa tanda tangan.

## Struktur proyek

```
FuruGit/
├── app/
│   ├── build.gradle
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── res/                          Tema (satu per warna aksen), font (Qanelas), ikon, layout
│       └── java/com/furugit/app/
│           ├── App.kt                    Application: bahasa, mode tema, setup JGit
│           ├── MainActivity.kt           Activity tunggal: tab dan tumpukan halaman
│           ├── core/                     Bantuan bersama: common (I18n, error, log), security, storage, network
│           ├── git/                      Operasi Git (JGit) per area: repository, status, commit, branch, stash, remote, diff, history
│           ├── github/                   GitHub: auth, actions, artifacts, workflows, releases (updater)
│           ├── data/                     Preferences, backup, database
│           └── ui/                       Layar per tab plus components (Pal.kt, Glass*, Dialogs, BaseFragment)
├── docs/                                 FAQ dan Privasi (Inggris dan Indonesia), gambar
├── .github/                              Template issue dan PR, workflow (build, release), Dependabot, funding
├── README.md                             README dalam bahasa Inggris
├── CHANGELOG.md                          Catatan rilis
├── THIRD_PARTY_NOTICES.md
├── CONTRIBUTING.md
├── CODE_OF_CONDUCT.md
├── SECURITY.md
└── LICENSE
```

## Dokumentasi

- [docs/FAQ_ID.md](docs/FAQ_ID.md): pertanyaan umum dan pemecahan masalah.
- [docs/PRIVACY_ID.md](docs/PRIVACY_ID.md): apa yang disimpan di perangkat dan kapan aplikasi memakai internet.
- [CHANGELOG.md](CHANGELOG.md): catatan rilis.

## Berkontribusi

Laporan bug dan pull request sangat diterima. Baca [CONTRIBUTING.md](CONTRIBUTING.md) lebih dulu dan ikuti [Code of Conduct](CODE_OF_CONDUCT.md). Untuk masalah keamanan lihat [SECURITY.md](SECURITY.md).

## Lisensi

FuruGit berlisensi **GNU General Public License v3.0**. Lihat [LICENSE](LICENSE). Library pihak ketiga tetap memakai lisensinya sendiri, lihat [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Kredit

- Dibuat oleh **Fueeru** ([@Fueeru26](https://github.com/Fueeru26)).
- [JGit](https://www.eclipse.org/jgit/) (Eclipse Foundation): mesin Git.
- Desain mengikuti aplikasi lain milik pembuatnya, [FuruArc](https://github.com/Fueeru26/FuruArc).
