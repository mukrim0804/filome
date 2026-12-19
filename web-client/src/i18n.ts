export type AppLanguage = "id" | "en";

export interface WebStrings {
  language: AppLanguage;
  // Sidebar & Navigation
  folders: string;
  videos: string;
  allVideos: string;
  history: string;
  watchHistory: string;
  devices: string;
  pairedDevices: string;
  syncLibrary: string;
  syncing: string;
  settings: string;
  light: string;
  dark: string;
  // Top bar & Menus
  searchPlaceholder: string;
  viewSortOptions: string;
  resetWatchHistory: string;
  resumeLast: string;
  recentHistory: string;
  viewAll: string;
  // Sub-toolbar & filters
  filterAll: string;
  filterNew: string;
  filterWatching: string;
  filterWatched: string;
  newFolder: string;
  newSubfolder: string;
  manageFolder: string;
  select: string;
  done: string;
  // Multi-select
  selected: string;
  selectAll: string;
  clear: string;
  move: string;
  remove: string;
  playQueue: string;
  // Directory Picker ("Move Here")
  rootDirectory: string;
  moviesBucket: string;
  moveHere: string;
  moveToRoot: string;
  moveToMovies: string;
  newFolderShort: string;
  noSubfoldersHere: string;
  changeFolderLocation: string;
  destination: string;
  alreadyHereHint: string;
  // Common
  cancel: string;
  apply: string;
  saveChanges: string;
  saveFolderChanges: string;
  saving: string;
  moving: string;
  enabled: string;
  disabled: string;
  // Empty states
  emptyLibraryTitle: string;
  emptyLibraryDesc: string;
  createEmptyFolder: string;
  createEmptySubfolder: string;
  emptyFolderTitle: string;
  emptyFolderDesc: string;
  noHistoryTitle: string;
  noHistoryDesc: string;
  noMatchingTitle: string;
  // Manage Video / Folder
  manageVideo: string;
  videoTitle: string;
  filomeFolder: string;
  filomeFolderHint: string;
  folderNameLabel: string;
  folderLocationLabel: string;
  folderLocationHint: string;
  sortOrderHint: string;
  markAsNew: string;
  removeFromFilome: string;
  removeFolderFromFilome: string;
  confirmRemove: string;
  // Reset History Dialog
  resetHistoryTitle: string;
  resetHistoryBody: string;
  resetAllHistory: string;
  // Settings Modal
  settingsTitle: string;
  settingsGeneralSection: string;
  settingsLanguage: string;
  settingsLanguageNote: string;
  settingsAppearance: string;
  settingsPlaybackSection: string;
  settingsDefaultSpeed: string;
  settingsSeekStep: string;
  settingsAutoPlayNext: string;
  settingsAutoPlayNextDesc: string;
  settingsResumePosition: string;
  settingsResumePositionDesc: string;
  settingsDefaultAspect: string;
  settingsSubtitleSection: string;
  settingsSubFontSize: string;
  settingsSubOutline: string;
  settingsSubBgOpacity: string;
  settingsLibrarySection: string;
  settingsAboutSection: string;
  settingsAboutDesc: string;
}

const ID_STRINGS: WebStrings = {
  language: "id",
  folders: "Folder",
  videos: "Video",
  allVideos: "Semua Video",
  history: "Histori",
  watchHistory: "Histori Tontonan",
  devices: "Perangkat",
  pairedDevices: "Perangkat Terhubung",
  syncLibrary: "Sinkron Pustaka",
  syncing: "Menyinkronkan...",
  settings: "Pengaturan",
  light: "Terang",
  dark: "Gelap",
  searchPlaceholder: "Cari video...",
  viewSortOptions: "Tampilan & Urutan",
  resetWatchHistory: "Reset Histori Tontonan...",
  resumeLast: "Lanjut Tonton",
  recentHistory: "Baru Ditonton",
  viewAll: "Lihat semua",
  filterAll: "Semua",
  filterNew: "Baru",
  filterWatching: "Ditonton",
  filterWatched: "Selesai",
  newFolder: "+ Folder Baru",
  newSubfolder: "+ Subfolder",
  manageFolder: "Kelola Folder",
  select: "Pilih",
  done: "Selesai",
  selected: "dipilih",
  selectAll: "Pilih Semua",
  clear: "Batal",
  move: "Pindah",
  remove: "Hapus",
  playQueue: "Putar Antrean",
  rootDirectory: "Utama",
  moviesBucket: "Movies & Videos",
  moveHere: "Pindahkan ke Sini",
  moveToRoot: "Pindahkan ke Utama",
  moveToMovies: "Pindahkan ke Movies",
  newFolderShort: "+ Folder",
  noSubfoldersHere: "Tidak ada subfolder di dalam direktori ini. Klik tombol di bawah untuk memindahkan ke sini.",
  changeFolderLocation: "Pindahkan ke Folder Lain...",
  destination: "Tujuan",
  alreadyHereHint: "Folder ini sudah berada di direktori ini. Masuk ke folder lain untuk memindahkan.",
  cancel: "Batal",
  apply: "Terapkan",
  saveChanges: "Simpan Perubahan",
  saveFolderChanges: "Simpan Nama Folder",
  saving: "Menyimpan...",
  moving: "Memindahkan...",
  enabled: "Aktif",
  disabled: "Nonaktif",
  emptyLibraryTitle: "Pustaka HP masih kosong",
  emptyLibraryDesc: "Buka FILOME di Android untuk memindai folder lokal, atau buat struktur folder kosong di sini terlebih dulu.",
  createEmptyFolder: "+ Buat Folder Kosong",
  createEmptySubfolder: "+ Buat Subfolder Kosong",
  emptyFolderTitle: "Folder Kosong",
  emptyFolderDesc: "belum berisi video. Buat subfolder baru di sini, pindai langsung ke folder ini dari Android FILOME, atau pindahkan folder/video lain ke sini.",
  noHistoryTitle: "Belum ada histori tontonan",
  noHistoryDesc: "Video yang Anda putar di Android atau Laptop akan muncul otomatis di sini.",
  noMatchingTitle: "Tidak ada video yang cocok",
  manageVideo: "Kelola Video",
  videoTitle: "Judul Video",
  filomeFolder: "Folder di FILOME",
  filomeFolderHint: "Masuk ke direktori tujuan untuk memindahkan video ini. File asli di HP tidak dipindahkan.",
  folderNameLabel: "Nama Folder di FILOME",
  folderLocationLabel: "Lokasi Direktori di FILOME",
  folderLocationHint: "Masuk ke direktori tujuan untuk memindahkan folder ini ke dalam folder lain atau kembali ke Utama.",
  sortOrderHint: "Urutan Tampil (angka kecil lebih atas)",
  markAsNew: "Tandai sebagai Baru",
  removeFromFilome: "Hapus dari Akses FILOME...",
  removeFolderFromFilome: "Hapus Folder dari Akses FILOME...",
  confirmRemove: "Konfirmasi Hapus",
  resetHistoryTitle: "Reset Histori Tontonan?",
  resetHistoryBody: "Yakin ingin mereset semua histori tontonan? Posisi resume di HP dan Laptop akan dihapus dan seluruh video kembali berlabel NEW.",
  resetAllHistory: "Reset Semua Histori",
  settingsTitle: "Pengaturan",
  settingsGeneralSection: "UMUM & BAHASA",
  settingsLanguage: "Bahasa Aplikasi",
  settingsLanguageNote: "Tersedia Indonesia & Inggris. Bahasa tambahan akan hadir di major update berikutnya.",
  settingsAppearance: "Tema Tampilan",
  settingsPlaybackSection: "PEMUTAR VIDEO",
  settingsDefaultSpeed: "Kecepatan Putar Default",
  settingsSeekStep: "Interval Lompat (Skip)",
  settingsAutoPlayNext: "Putar Episode Berikutnya Otomatis",
  settingsAutoPlayNextDesc: "Lanjut otomatis ke video berikutnya di folder saat pemutaran selesai.",
  settingsResumePosition: "Lanjutkan Posisi Terakhir",
  settingsResumePositionDesc: "Otomatis mulai dari menit terakhir yang ditonton (HP ↔ Laptop).",
  settingsDefaultAspect: "Rasio Layar Default",
  settingsSubtitleSection: "SUBTITLE DEFAULT",
  settingsSubFontSize: "Ukuran Font Subtitle",
  settingsSubOutline: "Outline & Bayangan Teks",
  settingsSubBgOpacity: "Transparansi Latar Subtitle",
  settingsLibrarySection: "PUSTAKA & HISTORI",
  settingsAboutSection: "TENTANG FILOME",
  settingsAboutDesc: "FILOME v0.1.1-beta · Personal Local Media Streaming (Zero-Cloud, Direct Play).",
};

const EN_STRINGS: WebStrings = {
  language: "en",
  folders: "Folders",
  videos: "Videos",
  allVideos: "All Videos",
  history: "History",
  watchHistory: "Watch History",
  devices: "Devices",
  pairedDevices: "Paired Devices",
  syncLibrary: "Sync Library",
  syncing: "Syncing...",
  settings: "Settings",
  light: "Light",
  dark: "Dark",
  searchPlaceholder: "Search videos...",
  viewSortOptions: "View & Sort Options",
  resetWatchHistory: "Reset Watch History...",
  resumeLast: "Resume Last",
  recentHistory: "Recent History",
  viewAll: "View all",
  filterAll: "All",
  filterNew: "New",
  filterWatching: "Watching",
  filterWatched: "Watched",
  newFolder: "+ New Folder",
  newSubfolder: "+ Subfolder",
  manageFolder: "Manage Folder",
  select: "Select",
  done: "Done",
  selected: "selected",
  selectAll: "Select All",
  clear: "Clear",
  move: "Move",
  remove: "Remove",
  playQueue: "Play Queue",
  rootDirectory: "Home",
  moviesBucket: "Movies & Videos",
  moveHere: "Move Here",
  moveToRoot: "Move to Home (Root)",
  moveToMovies: "Move to Movies",
  newFolderShort: "+ Folder",
  noSubfoldersHere: "No subfolders inside this directory. Click the button below to move items here.",
  changeFolderLocation: "Move to Another Folder...",
  destination: "Destination",
  alreadyHereHint: "This folder is already inside this directory. Open another folder to move.",
  cancel: "Cancel",
  apply: "Apply",
  saveChanges: "Save Changes",
  saveFolderChanges: "Save Folder Name",
  saving: "Saving...",
  moving: "Moving...",
  enabled: "On",
  disabled: "Off",
  emptyLibraryTitle: "Your phone library is empty",
  emptyLibraryDesc: "Open FILOME on Android to scan local folders, or create an empty folder structure here first.",
  createEmptyFolder: "+ Create Empty Folder",
  createEmptySubfolder: "+ Create Empty Subfolder",
  emptyFolderTitle: "Empty Folder",
  emptyFolderDesc: "has no videos yet. Create a subfolder here, scan directly into this folder from Android FILOME, or move other folders/videos here.",
  noHistoryTitle: "No watch history yet",
  noHistoryDesc: "Videos you play on Android or Laptop will appear here automatically.",
  noMatchingTitle: "No matching videos",
  manageVideo: "Manage Video",
  videoTitle: "Video Title",
  filomeFolder: "FILOME Folder",
  filomeFolderHint: "Browse into any target directory to move this video. The original file on your phone is not moved.",
  folderNameLabel: "FILOME Folder Name",
  folderLocationLabel: "Directory Location in FILOME",
  folderLocationHint: "Browse into any target directory to move this folder inside another folder or back to Home.",
  sortOrderHint: "Sort Order (lower appears first)",
  markAsNew: "Mark as New",
  removeFromFilome: "Remove from FILOME Access...",
  removeFolderFromFilome: "Remove Folder from FILOME Access...",
  confirmRemove: "Confirm Remove",
  resetHistoryTitle: "Reset Watch History?",
  resetHistoryBody: "Are you sure you want to clear all watch history? Resume positions on Phone and Laptop will be deleted and all videos marked NEW.",
  resetAllHistory: "Reset All History",
  settingsTitle: "Settings",
  settingsGeneralSection: "GENERAL & LANGUAGE",
  settingsLanguage: "App Language",
  settingsLanguageNote: "English & Indonesian available now. Additional languages coming in the next major update.",
  settingsAppearance: "Appearance",
  settingsPlaybackSection: "VIDEO PLAYER",
  settingsDefaultSpeed: "Default Playback Speed",
  settingsSeekStep: "Seek Skip Interval",
  settingsAutoPlayNext: "Auto-Play Next Episode",
  settingsAutoPlayNextDesc: "Automatically advance to the next video in the folder when playback ends.",
  settingsResumePosition: "Resume Last Position",
  settingsResumePositionDesc: "Automatically continue from your last watched timestamp (Phone ↔ Laptop).",
  settingsDefaultAspect: "Default Aspect Ratio",
  settingsSubtitleSection: "SUBTITLE DEFAULTS",
  settingsSubFontSize: "Subtitle Font Size",
  settingsSubOutline: "Text Outline & Shadow",
  settingsSubBgOpacity: "Subtitle Background Opacity",
  settingsLibrarySection: "LIBRARY & HISTORY",
  settingsAboutSection: "ABOUT FILOME",
  settingsAboutDesc: "FILOME v0.1.1-beta · Personal Local Media Streaming (Zero-Cloud, Direct Play).",
};

export function getStrings(lang: AppLanguage): WebStrings {
  return lang === "en" ? EN_STRINGS : ID_STRINGS;
}
