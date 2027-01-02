# AirCarLauncher

Peluncur (launcher) Android untuk head unit mobil: sederhana, modern, gaya kaca, dengan latar
Daihatsu Ayla 1.2 R Deluxe 2017 Orange Metallic.

- **Latar mengikuti waktu**: pagi (05.00), siang (10.00), sore (15.30), malam (18.15).
- **Tujuh pemandangan**: kota, pegunungan, hutan dengan Tangkuban Perahu di belakangnya, kebun teh Puncak, sawah berundak dengan Gunung
  Ciremai, danau, atau laut.
- **29 kota punya suasana sendiri**: Jakarta padat dan gemerlap dengan Monas dan GBK, Bandung lebih lapang dengan Gedung
  Sate dan Tangkuban Perahu. Lihat [Suasana kota](#suasana-kota).
- **Pemandangan bisa mengikuti lokasi GPS** (Pengaturan › Pemandangan › Otomatis). Lihat [Pemandangan otomatis](#pemandangan-otomatis).
- **Kamera 360 sebagai latar**: keadaan asli di sekeliling mobil, dari kamera lewat aplikasi 360 Viewer. Lihat [Kamera 360](#kamera-360).
- **Mobil dan warnanya bisa diganti**: Ayla 1.2 R Deluxe 2017, Ayla 1.2 R 2020, Agya 1.2 TRD S 2017, Agya 1.2 G 2020, atau Wuling Air ev Long Range, dalam warna yang memang dijual.
- **Nomor plat bisa diganti**, papan putih dengan huruf hitam. Mobil listrik memakai lis biru di bawahnya; jenis platnya bisa dipilih
  sendiri di Pengaturan (Otomatis, Putih, Putih-biru).
- **Langit mengikuti cuaca** di sekitar mobil, dari pengamatan bandara terdekat: cerah, berawan, mendung, kabut, hujan, badai.
- **Roda berputar dan jalan bergerak** sesuai kecepatan GPS, dan berhenti saat mobil berhenti.
- **Bodi mobil naik turun saat mobil terguncang**, menurut sensor guncangan head unit. Rodanya tetap di jalan.
- **Ban yang kurang angin berkedip** kuning, atau merah kalau bocor, menurut sensor tekanan ban USB. Ban di sisi kanan
  terlihat menembus bodi. Ada simulasinya.
- **Pantulan di bodi mobil ikut bergerak** dan menyesuaikan pemandangan: gedung dan lampu jalan di kota, pucuk pinus di
  hutan, punggung gunung, atau laut terbuka.
- **Kartu musik** menampilkan apa pun yang sedang diputar: Bluetooth, YouTube, YouTube Music, Spotify, dan lainnya.
- **Kartu navigasi CarPlay**: arah belok, jarak, nama jalan, dan waktu tiba dari CarLink, tampil selama ada rute.
- **Kartu navigasi Google Maps**: kartu yang sama, untuk Maps yang jalan di head unit itu sendiri.
- **Lanjut otomatis**: musik yang berhenti karena suara arahan navigasi diputar lagi setelah suaranya selesai.
- **Suara keluar**: suara tetap lewat perangkat ini ("This phone") walaupun Bluetooth tersambung, untuk AI box yang suaranya ke mobil lewat USB.
- **Ukuran tulisan**: kecil, normal, besar, atau sangat besar.
- **Musik Bluetooth**: membuka aplikasi musik Bluetooth sebentar setiap head unit menyala, supaya suaranya keluar.
- **Kembali otomatis**: launcher ini tampil lagi kalau launcher bawaan head unit muncul sendiri.
- **18 pintasan** di 3 halaman, daftar aplikasi, status sinyal, Wi-Fi, Bluetooth, dan km/jam.

## Pasang

1. Salin APK ke head unit, lalu buka untuk memasangnya (izinkan "sumber tidak dikenal"). Minimal Android 6.0.
2. Tekan tombol Home, pilih **AirCarLauncher**, lalu **Selalu**.
3. Izinkan **Lokasi**. Ini dipakai untuk kecepatan dan cuaca.
4. Ketuk kartu musik, lalu aktifkan **Kontrol musik AirCarLauncher** (akses notifikasi). Tanpa izin ini, Android tidak
   memberi tahu lagu yang sedang diputar.
5. Kalau memakai [CarLink](https://github.com/F-e-n-y-x/CarLink), launcher meminta izin sekali untuk menampilkan kartu
   navigasi. Pilih **Buat** (Create).

Kalau head unit tidak punya layar izin akses notifikasi, izinnya bisa diberikan lewat ADB:

```
# Android 8.1 ke atas
adb shell cmd notification allow_listener com.ekatama.carlauncher/com.ekatama.carlauncher.MediaAccessService

# Android 6 sampai 8.0 (mengganti seluruh daftar; aplikasi lain yang sudah ada digabung dengan tanda ":")
adb shell settings put secure enabled_notification_listeners com.ekatama.carlauncher/com.ekatama.carlauncher.MediaAccessService
```

Kalau layar izin untuk kartu navigasi yang tidak ada, jalankan ini, lalu aktifkan **Kartu navigasi CarPlay** di Pengaturan:

```
adb shell appwidget grantbind --package com.ekatama.carlauncher --user 0
```

## Pakai

- **Tekan lama** sebuah pintasan untuk mengganti aplikasinya. Geser baris pintasan untuk pindah halaman.
- **Pengaturan** (roda gigi): pilih pemandangan, ganti mobil, warna, dan nomor plat, kunci waktu atau cuaca tertentu, coba mode demo 60 km/jam, sembunyikan angka km/jam.
- Pintasan Telepon dan Android Auto mencari aplikasi bawaan head unit yang umum. Kalau tidak ketemu, pilih sendiri.

### Mode ringan

**Pengaturan › Grafis** punya tiga pilihan. Baris kecil di bawahnya menampilkan mode, resolusi latar, dan fps terakhir.

- **Otomatis** (bawaan): mulai dengan mode penuh, lalu pindah ke mode ringan kalau HU terukur tidak kuat. HU dengan RAM di
  bawah 2,5 GB atau maksimal 4 inti langsung memakai mode ringan.
- **Ringan**: 30 fps, latar paling besar setara 1280×720, dan pantulan di bodi mobil diam. Mobil, bayangan, dan panel kaca
  digambar sekali lalu dipakai ulang; yang digambar terus hanya langit, jalan, dan roda.
- **Penuh**: mengikuti layar (biasanya 60 fps). Kalau tidak kuat, hanya ketajaman latarnya yang turun.

Di semua mode, latar berhenti digambar saat mobil berhenti, kecuali saat hujan, badai, terguncang, atau ada ban yang berkedip.

### Cuaca

Cuaca otomatis adalah pengamatan saat ini, bukan prakiraan: laporan METAR dari bandara terdekat dalam 60 km, yang terbit
tiap 30-60 menit. Laporan yang lebih tua dari 100 menit tidak dipakai. Kalau tidak ada, langitnya berawan biasa tanpa hujan
dan suhunya tidak ditampilkan. Baris kecil di bawah **Pengaturan › Cuaca** menampilkan bandara, jarak, dan jamnya. Hujan
lokal bisa tetap meleset: bandaranya kering, tempatmu hujan.

### Tekanan ban

**Pengaturan › Tekanan ban** punya tiga pilihan: **Mati** (bawaan), **Sensor USB**, dan **Simulasi**. Ban berkedip kuning di
bawah **Batas kurang** (bawaan 28 psi; sesuaikan dengan stiker di pilar pintu), dan merah kalau sensornya melaporkan bocor
atau tekanannya di bawah 75% dari batas itu. Ketuk rodanya di layar utama untuk melihat angkanya selama 6 detik.
Di simulasi, ketuk ban di Pengaturan untuk mengganti keadaannya.

Sensor USB: penerima dengan chip CH340 (1a86:7523 atau 1a86:5523) yang berbicara `55 AA` pada 19200 baud, seperti yang dijual
bersama aplikasi `com.syt.tmps`. **Bagian ini ditulis dari dokumentasi protokol dan belum pernah dicoba dengan alatnya.**

1. Pasangkan sensornya lewat aplikasi bawaan. Hasilnya tersimpan di penerima.
2. Tutup paksa aplikasi itu dan matikan mulai otomatisnya: hanya satu aplikasi yang bisa memegang penerimanya.
3. Pilih **Sensor USB**, izinkan akses USB, dan centang "selalu" kalau ditawarkan.

**Bunyi peringatan** (bawaan nyala): dua nada sekali saat ban mulai kurang, enam nada cepat saat bocor yang diulang dua kali
berjarak satu menit. Bunyinya juga terdengar saat aplikasi lain tampil, mengikuti volume media, dan tidak menjeda musik.
Gambarnya sendiri hanya ada di layar utama. Protokolnya dipelajari
dari [cedricp/USB-TPMS](https://github.com/cedricp/USB-TPMS), [SamSkjord/TPMS](https://github.com/SamSkjord/TPMS), dan
[zugetor/usb-tpms-reverse-engineer](https://github.com/zugetor/usb-tpms-reverse-engineer).

### Lampu mobil

**Pengaturan › Lampu mobil**: **Otomatis** (bawaan, menyala saat latar gelap atau hujan), **Ikut lampu asli**,
**Ikut jam**, atau **Nyala**.

**Ikut jam** menyalakan lampu di antara dua jam yang bisa diubah (bawaan 17.30 sampai 06.00), apa pun latar dan cuacanya.

**Ikut lampu asli**: head unit meredup saat lampu senja dinyalakan karena menerima tegangan di kabel ILL. Cara memberitahukannya ke aplikasi
berbeda di tiap merek, jadi launcher ini mengenalinya sendiri: matikan lampu, nyalakan, lalu matikan lagi. Hal yang ikut
berubah (pengaturan sistem, properti, mode malam, atau kecerahan layar) dipakai sebagai tanda dan dicek tiap detik selama
launcher terlihat. Tidak perlu izin apa pun. Batasannya:

- Kalau head unit meredupkan layar tanpa jejak yang bisa dibaca aplikasi, tandanya tidak akan ditemukan.
- Lampu senja dan lampu utama tidak bisa dibedakan.
- Kalau tandanya hanya kecerahan layar, mengubah kecerahan dengan tangan bisa ikut terbaca sebagai lampu.

### Guncangan

Launcher membaca akselerometer head unit dan mengambil bagian naik-turunnya saja, jadi posisi pasang head unit tidak
berpengaruh dan rem atau tikungan hampir tidak terasa. Getaran mesin diabaikan. Roda belakang menyusul roda depan sesuai
kecepatan. Pilihannya di **Pengaturan › Guncangan**: **Sensor** (bawaan), **Ikut kecepatan**, **Demo guncangan** untuk
melihat gerakannya sambil parkir, dan **Mati**. Baris kecil di bawahnya menampilkan angka sensornya.

Banyak head unit tidak punya akselerometer. Untuk itu ada **Ikut kecepatan**: guncangan halus buatan yang makin sering dan
makin terasa saat mobil makin cepat, dan tidak ada saat berhenti. Itu bukan guncangan jalan yang sebenarnya.

### Lanjut otomatis

Untuk head unit yang menghentikan musik CarPlay saat ada suara arahan dan tidak melanjutkannya. Nyalakan di
**Pengaturan › Lanjut otomatis** (bawaan: Mati). Sekitar 2 detik setelah suara arahan selesai, launcher menekan "putar"
kalau musiknya berhenti gara-gara arahan itu. Tetap bekerja saat CarPlay tampil di depan.

- Perlu Android 8 ke atas dan izin kontrol musik.
- Musik yang dijeda sendiri tidak diputar lagi, kecuali dijeda dalam beberapa detik di sekitar suara arahan. Saat
  menelepon, launcher tidak menekan apa-apa.
- Baris kecil di bawahnya menampilkan jam suara arahan terakhir. Kalau jamnya tidak muncul setelah ada arahan, head unit
  memutar suaranya lewat jalur lain dan fitur ini tidak bisa bekerja.

### Suara keluar

Untuk AI box (misalnya Carlinkit) yang suaranya masuk ke mobil lewat USB: kalau Bluetooth-nya juga tersambung ke mobil,
Android memindahkan suara ke Bluetooth, padahal mobil tidak sedang memutar sumber itu. **Pengaturan › Suara keluar › Selalu
This phone** (bawaan: Ikut sistem) mengembalikannya untuk semua aplikasi.

- Perlu Android 8 ke atas dan izin kontrol musik.
- Android hanya mengizinkan ini selama launcher sendiri memutar sesuatu, jadi ia memutar audio kosong di samping musiknya. Setiap
  aplikasi lain mulai bersuara, Android sempat kembali ke Bluetooth, sehingga suara bisa hilang sekejap.
- Bluetooth-nya tetap tersambung, jadi tombol lagu di setir tetap jalan. Biarkan **Audio media** di pengaturan Bluetooth
  tercentang: tanpa itu, tombol next dan previous dari setir tidak sampai ke perangkat ini.
- Baris kecil di bawahnya menampilkan jalur suara yang sebenarnya.

### Musik Bluetooth

Untuk head unit yang baru mengeluarkan suara Bluetooth setelah aplikasi musik Bluetooth-nya dibuka. Pilih aplikasinya di
**Pengaturan › Musik Bluetooth** (bawaan: Mati). Setiap head unit menyala atau bangun dari tidur, launcher membukanya
5 detik, lalu kembali ke beranda. Tombol **Coba** menjalankannya saat itu juga.

### Kembali otomatis

Sebagian head unit membuka launcher bawaannya langsung, misalnya setelah menyala atau saat aplikasi ditutup, walaupun launcher
utamanya sudah diganti. Nyalakan di **Pengaturan › Kembali otomatis** (bawaan: Mati), lalu izinkan di layar Aksesibilitas.

- Hanya bekerja selama AirCarLauncher menjadi launcher utama. Launcher bawaan bisa terlihat sekejap.
- Launcher bawaan yang dibuka sendiri dari pintasan atau **Aplikasi** dibiarkan sampai tombol Home ditekan.
- Kalau ada aplikasi lain di atasnya, misalnya kamera mundur, launcher tidak menutupinya. Kalau keduanya muncul bersamaan,
  launcher mundur lagi ke belakangnya.
- Kalau launcher bawaan muncul lagi terus (lebih dari 3 kali dalam 30 detik), fitur ini berhenti 5 menit.
- Yang dibaca hanya nama aplikasi yang sedang tampil. Isi layar tidak dibaca, dan tidak ada yang disimpan atau dikirim.
- Android 13 ke atas bisa menolak izinnya untuk aplikasi dari luar Play Store. Buka info aplikasi AirCarLauncher, menu titik tiga,
  **Izinkan setelan terbatas**, lalu coba lagi.

Kalau head unit tidak punya layar Aksesibilitas, izinnya bisa diberikan lewat ADB. Lihat dulu isi yang ada, karena perintah kedua
menggantinya (tombol setir CarLink juga memakai daftar ini). Gabungkan dengan tanda ":":

```
adb shell settings get secure enabled_accessibility_services
adb shell settings put secure enabled_accessibility_services com.ekatama.carlauncher/com.ekatama.carlauncher.AutoReturn
adb shell settings put secure accessibility_enabled 1
```

### Batasan kartu musik

Judul dan sampul datang dari aplikasi pemutarnya. Aplikasi radio atau Bluetooth bawaan sebagian head unit tidak
membagikannya ke Android. Di Android 8 ke atas kartu tetap menampilkan "Sedang diputar" selama suaranya lewat Android;
radio analog yang langsung ke amplifier tidak terdeteksi.

Kalau suara CarPlay dialihkan ke Bluetooth mobil, CarLink sampai versi 1.0.18 tidak terlihat sebagai pemutar oleh Android.
Judul lagunya lalu diambil dari widget navigasinya (perlu **Kartu navigasi CarPlay** aktif), tanpa sampul album. Tombolnya
dikirim lewat Bluetooth mobil, jadi berfungsi atau tidaknya tergantung head unit.

### Batasan kartu navigasi

Isinya dibaca dari widget "CarPlay navigation" milik CarLink (atau DiPlay), jadi hanya muncul saat aplikasi peta di iPhone
mengirim arah belok ke mobil. Apple Maps melakukannya; aplikasi lain tergantung pembuatnya. Peta bergeraknya tidak ikut
tampil: CarLink mematikannya untuk mobil selain BYD. Ketuk kartu untuk membuka CarPlay.

Selama CarPlay tersambung, pintasan CarLink di beranda dan kartu musiknya langsung kembali ke layar CarPlay. Halaman utama
CarLink tetap bisa dibuka lewat **Aplikasi**. Ini juga memakai widget tadi, jadi kartu navigasinya harus aktif.

CarLink membuang arahnya kalau iPhone diam 30 detik, misalnya saat mobil berhenti. Karena itu launcher terus mendengarkan di
belakang CarPlay dan menahan arah terakhir, sedikit diredupkan: sampai 10 menit selama mobil diam, atau 1 menit
setelah mobil jalan lagi dengan perkiraan sisa jarak (±). Gangguan singkat, seperti rute yang dihitung ulang, ditahan 20 detik.

Selama beranda terbuka dan tidak ada kabar 5 detik (bisa diganti 2 atau 10 di **Pengaturan › Cek navigasi**), launcher mendaftar ulang dan mengambil sendiri isi kartunya, karena Android
bisa memutus pendaftarannya tanpa memberi tahu. Kalau CarLink tetap diam, widgetnya diganti baru supaya digambar lagi. Ini hanya
bisa kalau izinnya diberikan dengan centang "selalu izinkan".

Baris kecil di bawah **Pengaturan › Kartu navigasi CarPlay** menjelaskan kenapa kartunya tidak tampil, termasuk kalau CarLink
belum terpasang atau perangkatnya tidak mendukung widget (sebagian AI box); ketuk untuk rinciannya. Kalau Android tidak
mendaftarkan widgetnya, launcher mencoba menyambung langsung dengan namanya, atau
meminta arahnya langsung ke CarLink (perlu versi CarLink yang punya izin `READ_NAVIGATION`). **Catatan navigasi**
memuat 12 perubahan terakhir beserta jamnya.

### Google Maps di head unit

Arah belok, jarak, nama jalan, dan waktu tiba dibaca dari notifikasi yang dipasang Google Maps selama memandu. Izinnya sama dengan
kartu musik (**Kontrol musik AirCarLauncher**). Notifikasi aplikasi lain tidak dibaca. Kalau CarPlay dan Maps memandu bersamaan,
CarPlay yang tampil, kecuali CarPlay sedang tidak memberi kabar. Ketuk kartu untuk membuka aplikasi yang sedang memandu.

Isi notifikasi itu bukan jalur resmi, jadi bisa berubah saat Maps diperbarui. **Pengaturan › Catatan Google Maps** menampilkan
tulisan aslinya. Catatan itu hanya disimpan di memori dan hilang saat launcher ditutup.

## Pemandangan otomatis

Aplikasi membawa peta kecil Indonesia (`app/src/main/assets/places.bin`, kotak sekitar 1,5 km) yang mencatat jenis daerah:

| Daerah | Pemandangan |
|---|---|
| Permukiman padat | Kota |
| Tinggi atau curam, dan terbuka | Pegunungan |
| Berpohon rapat | Hutan |
| Puncak (Megamendung sampai Ciloto), Ciwidey, Pangalengan, Ciater | Kebun teh |
| Sekitar danau atau waduk | Danau |
| Tepi pantai, di luar kota | Laut |
| Selain itu: dataran rendah, desa, kebun | Sawah |

- Kebun teh tidak bisa dibedakan dari hutan di citra satelit, jadi tempatnya didaftar sendiri di `places` pada
  `app/src/main/assets/scenery.json` (lintang, bujur, radius km). Gunung di belakangnya selalu Pangrango dan Gede.
- Peta dibaca di perangkat. Lokasi tidak dikirim ke mana pun, dan internet tidak diperlukan.
- Pemandangan baru dipasang setelah daerahnya berganti sekitar 2,5 km, atau sekitar 4 menit saat mobil diam. Setelah launcher
  tertutup aplikasi lain lebih dari 2 menit, pemandangan langsung disesuaikan.
- Tanpa sinyal GPS, atau di luar Indonesia, pemandangan terakhir dipertahankan.
- Jenis daerah dihitung dari citra satelit tahun 2021, jadi kawasan yang baru dibangun bisa masih terbaca sebagai sawah.

## Kamera 360

**Pengaturan › Pemandangan › Kamera 360** menampilkan keadaan asli di sekeliling mobil di belakang foto mobilnya. Pilihan ini
hanya ada kalau aplikasi [360 Viewer](https://github.com/rezaekatama/360viewer) versi 0.11.0 atau lebih baru terpasang.

1. Di 360 Viewer, nyalakan **Setelan › Latar untuk AirCarLauncher**.
2. Di launcher, pilih **Pengaturan › Pemandangan › Kamera 360**. Keadaan kameranya tertulis di bawah pilihan itu.

- Kamera dipegang 360 Viewer; launcher tidak memerlukan izin kamera. Kamera dilepas setiap kali launcher tertutup aplikasi lain.
- Pemandangan yang dipilih sebelumnya tampil selama kamera belum siap, dipakai aplikasi lain, atau tidak memberi gambar lebih dari 1 detik.
- Jalan, gedung, dan bayangan mobil buatan launcher tidak digambar dalam mode ini. Di luar jangkauan kamera hanya ada langit dan jalan polos.
- Gambarnya 15 kali per detik, juga saat mobil diam, jadi lebih berat daripada pemandangan biasa yang berhenti saat parkir.
- Gambar kamera diproyeksikan ke jalan datar, jadi benda tinggi di dekat mobil terlihat rebah. Ini bukan pengganti kamera parkir.

### Auto 360

**Pengaturan › Auto 360** menampilkan model 3D mobil di tengah gambar kameranya saat pelan, di studio gelap. Butuh 360 Viewer 0.12.0
atau lebih baru dengan **Latar untuk AirCarLauncher** menyala, izin lokasi, dan mobil *Ayla 1.2 R Deluxe 2017*: hanya itu yang punya
model 3D.

| Pengaturan | Arti |
|---|---|
| Aktif di bawah | Kamera tampil sesudah 2 detik di bawah kecepatan ini (bawaan 40 km/jam) |
| Mati di atas | Pemandangan kembali di atas kecepatan ini (bawaan 45 km/jam); paling sedikit 5 km/jam di atas yang pertama |
| Saat mundur | Mobil dilihat dari depan atas atau dari belakang atas. Mengetuk atap mobil saat mundur juga menukarnya, dan pilihannya tersimpan di sini |

- Menyalakannya memindahkan **Pemandangan** ke *Otomatis*. Sesudah itu boleh diganti; yang dipilih tampil di atas batas kecepatan.
- Di antara kedua batas, dan selama GPS hilang (terowongan, garasi), tampilannya tetap seperti sebelumnya.
- Maju: mobil dilihat dari belakang atas, menu dan kartu navigasi tetap ada.
- Mundur: kamera belakang menempati tempat kartu navigasi, dok aplikasi disembunyikan, dan garis jalur serta jaraknya tampil.
- Ban yang kurang angin berkedip kuning atau merah di tempatnya, termasuk yang tertutup bodi; tekanannya tampil kalau bannya diketuk.
  Layar 360 Viewer sendiri tidak menampilkannya.
- Ini hanya selama launcher di depan. Kalau aplikasi lain yang tampil (misalnya CarPlay), atau Auto 360 mati, 360 Viewer yang
  membuka layarnya saat mundur, seperti biasa.
- 360 Viewer tetap membuka layarnya sendiri kalau gambar di launcher tidak tampil dalam 1,2 detik atau berhenti di tengah mundur.
- Sinyal mundur dibaca 360 Viewer, jadi *Pantau sinyal kendaraan di latar belakang* di sana harus menyala.

Logikanya di `Parking.kt`; mobil, jalan, dan garisnya digambar 360 Viewer.

Pesan di antara kedua aplikasi dijelaskan di `docs/LATAR_LAUNCHER.md` pada repositori 360 Viewer. Kodenya di `CameraScene.kt`.

## Suasana kota

Selama pemandangannya kota, **Pengaturan › Suasana kota** menentukan kota mana yang tampil: sesuai lokasi (bawaan), atau
kota pilihan sendiri. Sebelum GPS pertama kali menemukan lokasi, yang tampil Jakarta.

| Kota | Yang bergantian lewat |
|---|---|
| Jakarta | Monas, GBK, Patung Selamat Datang, DPR/MPR, Patung Pancoran, Istiqlal |
| Bandung | Gedung Sate, Jembatan Pasupati; Tangkuban Perahu |
| Surabaya | Tugu Pahlawan, Jembatan Suramadu |
| Yogyakarta | Tugu Jogja, Candi Prambanan; Merapi |
| Semarang | Lawang Sewu; Ungaran |
| Palembang | Jembatan Ampera |
| Denpasar | Candi bentar; Batukaru sampai Agung |
| Bogor | Tugu Kujang, Istana Bogor; Gunung Salak |
| Bukittinggi, Padang | Jam Gadang, rumah gadang; pegunungan di sekitarnya |

Bodetabek, Solo, Malang, Cirebon, Tasikmalaya, Kediri, Mataram, Medan, Pekanbaru, Bandar Lampung, Pontianak,
Banjarmasin, Balikpapan, Samarinda, Makassar, Manado, Ambon, Ternate, dan Jayapura punya kepadatan, tinggi gedung, dan gunung
sendiri, tanpa ikon. Kota lain memakai suasana umum.

Tepi jalannya digambar terpisah: trotoar, taman pembatas, pohon peneduh dan palem, tiang lampu, halte, lampu merah dengan zebra
cross (masing-masing setiap 768 m), dan deretan bangunan di seberang jalan. Tidak ada iklan atau spanduk.

- Kota dengan `glow` 1,0 ke atas: hotel, mal dengan pintu masuk kaca, plaza dengan air mancur, gedung kantor, dan kafe.
- Kota lain: ruko, hotel dan mal yang lebih kecil, dan plaza.
- Kota dengan `busway` (Jakarta): halte besar Transjakarta di tengah jalan, dengan bus di depannya.
- Kota dengan `rail`: jalur layang dengan stasiun di belakang gedung, dan kereta yang menyalip mobil. Jakarta mendapat MRT, LRT,
  dan KRL; Bodetabek LRT dan KRL; Palembang LRT. Kereta hanya bergerak selama mobil berjalan.
- Lampu merahnya hijau selama mobil berjalan, dan merah saat mobil berhenti.

Gambarnya dibuat `tools/cities/street.html`; urutan pohon dan letak dinding samping gedung ada di `street.py`.

Angkanya ada di tabel `CITIES` dalam `tools/cities/cities.py`:

| Parameter | Arti |
|---|---|
| `tall` | banyaknya gedung tinggi, 0 sampai 1 |
| `high` | tinggi gedung tertinggi |
| `mid` | banyaknya gedung 5 sampai 20 lantai di dekat jalan |
| `glow` | terang lampu malam |
| `hills` | arah pandang ke gunung (derajat dari utara), pembesaran tingginya, dan bila perlu arah gunung yang harus tampak sejak awal |
| `green` | pohon besar di antara rumah, 0 sampai 1 |
| `marks` | ikon kota, menurut urutan lewat |
| `palms` | bagian pohon yang berupa palem |

Setelah angkanya diubah, jalankan `tools/cities/make.sh <folder kerja>` untuk membuat ulang gambarnya.

## Mobil dan warna

| Mobil | Warna |
|---|---|
| Ayla 1.2 R Deluxe 2017 | Orange Metallic, Icy White, Classic Silver Metallic, Dark Grey Metallic, Ultra Black, Red Solid |
| Ayla 1.2 R 2020 (facelift Maret 2020) | Orange Metallic, Yellow Metallic, Glittering Silver Metallic, Icy White, Dark Grey Metallic, Ultra Black, Red Solid |
| Agya 1.2 TRD S 2017 | Yellow, White, Silver Metallic, Grey Metallic, Black, Red |
| Agya 1.2 G 2020 (facelift Maret 2020) | Red, Orange Metallic, White, Silver Metallic, Grey Metallic, Black |
| Wuling Air ev Long Range | Pristine White, Lemon Yellow, Avocado Green, Peach Pink, Galaxy Blue (atap selalu hitam) |

Warna diingat untuk tiap mobil. Mobil dicat sekali saat dimuat, jadi warna lain tidak menambah kerja GPU.
Warna Ayla dari [Mobil123](https://www.mobil123.com/berita/ini-daftar-harga-varian-new-daihatsu-ayla/45006); warna Agya dari
[Auto2000](https://auto2000.co.id/berita-dan-tips/perbedaan-dasar-lima-tipe-toyota-agya) dan foto peluncurannya di
[Otodriver](https://otodriver.com/berita/2017/toyota-agya-facelift-resmi-dijual-harga-rp-127-151-jutaan-toybaijbaan), karena brosur resmi 2017 tidak ditemukan.
Warna 2020 dari Kumparan: [Ayla](https://kumparan.com/kumparanoto/new-ayla-facelift-2020-resmi-meluncur-simak-ini-detailnya-1t3TRfEl4Fs) dan
[Agya](https://kumparan.com/kumparanoto/12-ubahan-toyota-agya-facelift-2020-1t3o5eJAkrB). Keduanya tidak merinci warna per tipe, dan Agya hanya disebut warnanya tanpa nama resmi.
Kuning tidak ada untuk Agya 1.2 G 2020 karena menurut [TopGear](https://www.topgear.com.ph/news/car-news/2020-toyota-wigo-facelift-indonesia-a4354-20200320) hanya untuk TRD S.
Warna Air ev dari [Carmudi](https://www.carmudi.co.id/journal/tiga-varian-wuling-air-ev-dukung-mobilitas-berkelanjutan-dengan-beragam-kemudahan/). Nada warnanya diperkirakan dari foto.

Menambah mobil lain (jenis atau tahun lain) tidak perlu mengubah kode Kotlin selama sudut pandangnya sama:

1. Buat gambarnya 2048x1024 dan topeng catnya: `tools/cars/paint.py` untuk yang berangkat dari foto, `tools/cars/nose.py` untuk memasang muka dari foto mobil lain yang badannya sama (titik-titiknya di `CARS`).
   Hasilnya `car_<kunci>.webp`, `paint_<kunci>.png` (putih = cat), dan bila beda `gloss_<kunci>.png` (bagian yang memantul) dan `rim_<kunci>.png` (pelek).
2. Tambahkan satu entri di `app/src/main/assets/cars.json`: nama, pelek, sudut pelat, letak lampu, dan warnanya. Mobil yang ukurannya bukan ukuran Ayla juga butuh `stance` (letak roda, ban, dan bayangannya; lihat `Stance` di `Cars.kt`; `air_ev.py` menuliskannya sendiri). Warna tanpa `rgb` adalah warna asli gambarnya.

Perintah untuk membuat ulang mobil yang ada:

```
python3 tools/cars/paint.py tools/cars app/src/main/assets/tex
python3 tools/cars/nose.py tools/cars app/src/main/assets/tex <folder kerja>
python3 tools/cars/tread.py app/src/main/assets   # letak ban di gambar, supaya alurnya ikut berputar
```

Wuling Air ev dari foto mobil asli yang dibawa ke sudut launcher. Model 3D sederhana (`air_ev_body.py`, `air_ev_render.py`) hanya menjadi acuan
perspektif dan proporsinya (`air_ev_view.py`); perintah lengkapnya di awal `tools/cars/air_ev.py`.

## Bangun sendiri

```
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-release.apk
./gradlew :app:testDebugUnitTest
```

Perlu JDK 17+ dan Android SDK 35. APK rilis ditandatangani dengan kunci debug mesin yang membangunnya; ganti
`signingConfig` di `app/build.gradle.kts` kalau ingin kunci sendiri.

Pratinjau latar di browser, dengan shader dan gambar yang sama: jalankan `python3 -m http.server` di folder ini, lalu buka
`http://localhost:8000/tools/preview/index.html?part=sore&wx=rain&v=60` (tambahkan `&lite=1` untuk mode ringan,
`&scn=gunung|hutan|teh|sawah|danau|laut` untuk pemandangan lain, `&city=bandung` untuk kota lain, `&tyre=1,0,0,2` untuk ban yang kurang angin, `&plate=D+1234+XYZ` untuk plat lain (`&board=ev|white` untuk jenisnya), `&car=agya_2017&paint=white` untuk mobil dan warna lain, `&beam=1` atau `0` untuk lampu mobil,
`&cam=1` untuk langit dan jalan polos di luar jangkauan kamera 360, `&bob=9,-6` untuk bodi depan naik dan belakang turun sekian piksel).

## Data dan privasi

Untuk cuaca, kotak wilayah di sekitar koordinat yang dibulatkan ke 0,1 derajat (sekitar 11 km) dikirim ke NOAA Aviation
Weather Center. Pemandangan otomatis tidak mengirim lokasi. Gambar kamera 360 hanya ditampilkan, tidak disimpan atau dikirim. Selain itu aplikasi hanya
mengunduh sampul album bila pemutar memberikannya sebagai tautan. **Kembali otomatis** tidak menyimpan atau mengirim apa pun.

## Kredit

- Foto dasar mobil: [Moladin](https://moladin.com/news/daihatsu-ayla-r-2017-bekas/). Latar, pelat, dan roda depannya
  disunting; pelek dan dinding ban depan dibuat dari foto roda asli kiriman pemilik mobil. **Hak cipta foto milik pemiliknya: untuk pemakaian pribadi, jangan disebarkan tanpa izin.**
- Muka mobil lain, semuanya [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/); dicerminkan, diputar ke sudut gambar kita, dan dicat ulang (`tools/cars/nose.py`):
  - Agya 2017: foto [Agya 1.2 G TRD S 2017](https://commons.wikimedia.org/wiki/File:2017_Toyota_Agya_1.2_G_TRD_S_B101RA_%2820211006%29.jpg), emblem kedua Agya dari [Agya 1.2 G 2017](https://commons.wikimedia.org/wiki/File:2017_Toyota_Agya_1.2_G_B101RA_%2820190515%29.jpg), keduanya oleh オーバードライブ83.
  - Agya 2020 (juga spion Ayla 2020): foto [Agya 1.2 G 2021](https://commons.wikimedia.org/wiki/File:2021_Toyota_Agya_1.2_G_%28Indonesia%29_front_view.jpg) oleh Andra Febrian, pelek dari [Agya 1.2 TRD S 2020](https://commons.wikimedia.org/wiki/File:2020_Toyota_Agya_1.2_TRD_S_%28front%29.jpg) oleh Alex Neman.
  - Ayla 2020: foto [Ayla 1.2 R 2021](https://commons.wikimedia.org/wiki/File:2021_Daihatsu_Ayla_1.2_R_%28Indonesia%29_front_view.jpg) oleh Andra Febrian; ukuran celah gril dilihat dari [Ayla 1.2 R 2021](https://commons.wikimedia.org/wiki/File:2021_Daihatsu_Ayla_1.2_R_B101RS_%2820211020%29.jpg).
- Wuling Air ev: foto [2023 Wuling Air EV Long Range](https://commons.wikimedia.org/wiki/File:2023_Wuling_Air_EV_Long_Range.jpg) oleh Chanokchon,
  [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/); dipotong, perspektifnya disesuaikan dengan sudut gambar kita, dibersihkan, dan dicat ulang
  (`tools/cars/air_ev.py`). Model 3D buatan sendiri hanya dipakai sebagai acuan perspektif.
- Nama dan lambang mobil milik pemiliknya masing-masing.
- Langit, aspal, dan pemandangan: [Poly Haven](https://polyhaven.com) (CC0). Pemandangan dibuat dari panorama Champagne
  Castle 1, Steinbach Field, Whipple Creek Regional Park 04, Immenstädter Horn, Radkow Lake, dan Dalkey View.
- Gunung di pemandangan hutan: Tangkuban Perahu dilihat dari Lembang, dihitung dari data ketinggian
  [Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) (Mapzen; di daerah ini dari SRTM, NASA/USGS).
- Pohon di pemandangan sawah: panorama Alkantstrand Radio Station, Sunny Rose Garden, dan Thompsons Bay Dawn dari Poly Haven
  (CC0). Gunungnya Ciremai, dihitung dari Terrain Tiles.
- Peta jenis daerah: © ESA WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA
  WorldCover consortium ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)), diolah menjadi kotak 1,5 km, dan
  ketinggian dari Terrain Tiles.
- Gedung, ikon, dan tepi jalan kota: model dan gambar sederhana buatan sendiri (`tools/cities`), tanpa foto; nama mal dan hotelnya karangan. Begitu juga kebun teh,
  sawah, vila, rumah kampung, dan Masjid At-Ta'awun. Pohonnya dari panorama Poly Haven di atas (CC0), pinusnya dari
  [Misty Pines](https://polyhaven.com/a/misty_pines) (CC0). Gunung di belakang kota dan kebun teh dihitung dari Terrain Tiles.
- Cuaca: [NOAA Aviation Weather Center](https://aviationweather.gov).
- Huruf pelat: Barlow Condensed (OFL, lisensinya di `app/src/main/assets/font/OFL.txt`).
