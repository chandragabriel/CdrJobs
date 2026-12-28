# CdrJobs 2.0.0 — Spesialisasi

Gunakan /jobs spec atau /jobs spec miner. Pilihan juga tersedia di menu utama dan pohon skill. Pilih ikon, baca ketentuan lalu konfirmasi. Satu pilihan per profesi inti. Pilihan pertama gratis mulai level 25. Jeda ganti 7 hari dihitung dari pilihan terakhir, termasuk pilihan pertama.

| Profesi | Jalur pertama | Jalur kedua |
|---|---|---|
| Miner | Highland Prospector, ore Y ≥ 0 (+12%) | Abyss Delver, ore Y < 0 (+15%) |
| Farmer | Field Keeper, panen biasa (+12%) | Exotic Cultivator, melon, labu, kakao atau nether wart (+20%) |
| Hunter | Wild Ranger, mob biasa (+12%) | Beast Slayer, mob berbahaya (+20%) |
| Lumberjack | Forester, kayu biasa (+12%) | Elder Warden, dark oak, cherry atau mangrove log (+18%) |
| Fisher | River Angler, di luar bioma laut (+12%) | Ocean Voyager, bioma laut (+15%) |

Hanya aksi yang sudah memberi XP profesi dan memenuhi kondisi yang dihitung. Bonus pasif berlaku setelah pengali skill dan ability. Pecahan XP disimpan. Pada setiap aksi cocok ke-10, hanya persentase bonus yang berlipat dua, misalnya 15% menjadi 30%. Tidak ada perubahan untuk XP admin, kontrak, PvP, profesi tambahan, atau hadiah uang. XP setelah level maksimum mengikuti aturan Mastery yang sudah ada.

Config.yml memuat specialization.enabled, level, switch-seconds, burst-every (0 untuk mematikan bonus berkala), dan bonus per jalur (0–100). Level minimum mengikuti batas level server. Perubahan melalui /cdrjobsadmin reload. Jika level diturunkan di bawah syarat, bonus berhenti sampai level cukup. Ganti jalur mengulang hitungan dan sisa pecahan XP tanpa menghapus level, skill, Mastery atau Trial. Rebirth mempertahankan jalur.

Admin dapat melihat pilihan di inspect dan export. Gunakan tombol Reset spesialisasi pada halaman profesi pemain atau /cdrjobsadmin resetspec <pemain> <profesi>. Perintah langsung berlaku tanpa konfirmasi. Reset profesi dan reset pemain ikut menghapus pilihan terkait.

## Uji sebelum produksi

Versi kandidat ini masih memerlukan aktivasi Cadera. Buat salinan folder CdrJobs saat server mati sebelum upgrade. Tabel job_specializations dibuat otomatis di cdrjobs.db. Uji di server Paper dengan data percobaan. Periksa navigasi, level 24/25, perubahan jalur saat cooldown, XP aktivitas biasa dan cocok, restart, Rebirth dan reset per profesi. Tidak membutuhkan AruAPI atau resource pack.
