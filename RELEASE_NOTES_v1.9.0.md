# CdrJobs 1.9.0 — Profession & Reward Editor

Vanilla chest menus, Java 21. Standalone Cadera activation still required. No new website or Neon changes. The five built-in paths keep their own progression and API.

## Contoh Blacksmith
1. Gunakan /cdrjobsadmin custom sebagai admin. Klik Buat profesi. Pilih Nama, klik pesan di chat lalu lengkapi /cjobsadmin input Blacksmith. Isi ikon IRON_INGOT. Gunakan /cjobsadmin input batal untuk kembali.
2. Buka Aktivitas, pilih SMELT, aktifkan, lalu isi target IRON_INGOT,GOLD_INGOT. Atur XP dan cooldown. Gunakan tanda minus untuk mengosongkan filter.
3. Pilih Hadiah. Misalnya 1 DIAMOND pada level 5 dengan peluang 100%. Pemicu 0 berarti setiap aksi yang diterima. Satu paket hadiah per profesi, dengan satu undian bersama. XP tetap diberikan. Hadiah level hanya dicoba saat melewati ambang untuk pertama kali.
4. Atur batas, aktifkan profesi, pratinjau, simpan lalu konfirmasi. Pemain membuka /jobs custom. Profesi aktif otomatis bila syaratnya terpenuhi. Pilih Lanjutkan draf jika inventaris tertutup. Draf bersifat sementara dan hilang saat keluar atau reload.

## Aturan
- BREAK mengecualikan blok yang tercatat dipasang pemain. PLACE hanya memberi hadiah satu kali per lokasi per jam, HARVEST menghitung blok tanaman matang yang dihancurkan. KILL mengecualikan pemain, mob spawner biasa, telur spawn dan hasil breeding. BREED dan KILL memakai nama EntityType.
- FISH memakai material hasil tangkapan, CRAFT per klik (shift-click dengan inventaris penuh diabaikan), SMELT per pengambilan hasil tungku, ENCHANT memakai material item. BREW memakai bahan yang dimasukkan manual ke slot bahan, satu hasil dalam 60 detik dalam radius 16 blok. Hopper dan shift-click bahan tidak didukung.
- Target kosong cocok untuk semua. Cooldown terpisah per aktivitas. Batas aksi dan uang per pemain per profesi direset tengah malam Asia/Jakarta. Batas uang berlaku pada Vault saja. Mode Survival dan Adventure, blacklist dunia diutamakan.
- Vault opsional. Item berlebih jatuh di dekat pemilik. Fate Essence masuk saldo global. Perintah memakai ID di custom-reward-commands dalam config.yml. Gunakan {uuid} atau {player}. Hanya daftarkan perintah yang aman untuk semua penerima. Kegagalan eksternal tidak dicoba ulang.
- professions/<uuid>.yml dicadangkan di professions/backups sebelum diubah atau dihapus. Progres custom-jobs.db dipertahankan saat definisi dihapus. Pulihkan file ke nama UUID asli. Reset profesi inti tidak menghapus progres profesi tambahan.
