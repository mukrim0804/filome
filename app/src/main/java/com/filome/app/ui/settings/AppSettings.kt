package com.filome.app.ui.settings

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

enum class AppLanguage(val code: String, val label: String) {
    ID("id", "Indonesia"),
    EN("en", "English");

    companion object {
        fun fromCode(code: String?): AppLanguage = when (code?.lowercase(Locale.US)) {
            "id", "in" -> ID
            "en" -> EN
            else -> if (Locale.getDefault().language.lowercase(Locale.US) in setOf("id", "in")) ID else EN
        }
    }
}

@Immutable
data class FilomeAppSettings(
    val language: AppLanguage = AppLanguage.ID,
    val isDarkTheme: Boolean = false,
    val defaultSpeed: Float = 1.0f,
    val seekStepSec: Int = 10,
    val autoPlayNext: Boolean = true,
    val resumeLastPosition: Boolean = true,
    val autoOrientation: Boolean = true,
    val defaultAspectKey: String = "FIT",
    val subFontSizeSp: Float = 18f,
    val subBgOpacity: Float = 0.78f,
    val subOutline: Boolean = true,
)

object FilomeSettingsStore {
    const val UI_PREFS = "filome_ui_prefs"
    const val PLAYER_PREFS = "filome_player_prefs"

    fun load(context: Context): FilomeAppSettings {
        val ui = context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
        val pl = context.getSharedPreferences(PLAYER_PREFS, Context.MODE_PRIVATE)
        return FilomeAppSettings(
            language = AppLanguage.fromCode(ui.getString("language", null)),
            isDarkTheme = ui.getBoolean("dark_theme", false),
            defaultSpeed = pl.getFloat("default_speed", 1.0f).coerceIn(0.5f, 2.0f),
            seekStepSec = pl.getInt("seek_step_sec", 10).coerceIn(5, 60),
            autoPlayNext = pl.getBoolean("auto_play_next", true),
            resumeLastPosition = pl.getBoolean("resume_last_position", true),
            autoOrientation = pl.getBoolean("auto_orientation", true),
            defaultAspectKey = pl.getString("default_aspect", "FIT") ?: "FIT",
            subFontSizeSp = pl.getFloat("sub_font_sp", 18f).coerceIn(12f, 34f),
            subBgOpacity = pl.getFloat("sub_bg_opacity", 0.78f).coerceIn(0f, 1f),
            subOutline = pl.getBoolean("sub_outline", true),
        )
    }

    fun save(context: Context, settings: FilomeAppSettings) {
        context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).edit()
            .putString("language", settings.language.code)
            .putBoolean("dark_theme", settings.isDarkTheme)
            .apply()
        context.getSharedPreferences(PLAYER_PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("default_speed", settings.defaultSpeed)
            .putInt("seek_step_sec", settings.seekStepSec)
            .putBoolean("auto_play_next", settings.autoPlayNext)
            .putBoolean("resume_last_position", settings.resumeLastPosition)
            .putBoolean("auto_orientation", settings.autoOrientation)
            .putString("default_aspect", settings.defaultAspectKey)
            .putFloat("sub_font_sp", settings.subFontSizeSp)
            .putFloat("sub_bg_opacity", settings.subBgOpacity)
            .putBoolean("sub_outline", settings.subOutline)
            .apply()
    }
}

@Immutable
data class AppStrings(
    val language: AppLanguage,
    // Bottom Nav
    val navVideos: String,
    val navHistory: String,
    val navServer: String,
    // Browser Tabs & Controls
    val folders: String,
    val allVideos: String,
    val list: String,
    val grid: String,
    val filterAll: String,
    val filterNew: String,
    val filterWatching: String,
    val filterWatched: String,
    val searchPlaceholder: String,
    // Menus
    val settings: String,
    val createEmptyFolder: String,
    val createEmptySubfolder: String,
    val renameOrRemoveFolder: String,
    val viewSortOptions: String,
    val manageSources: String,
    val rescanLibrary: String,
    val resetWatchHistory: String,
    // Multi-Select
    val selectAll: String,
    val clearSelection: String,
    val move: String,
    val remove: String,
    val play: String,
    // Directory Picker (Move Here)
    val rootDirectory: String,
    val moviesBucketLabel: String,
    val moveHere: String,
    val moveToRoot: String,
    val moveToMovies: String,
    val newFolderShort: String,
    val noSubfoldersHere: String,
    val chooseDestinationFolder: String,
    val changeFolderLocation: String,
    // Common
    val cancel: String,
    val save: String,
    val apply: String,
    val delete: String,
    val confirm: String,
    val enabled: String,
    val disabled: String,
    // Empty States
    val emptyLibraryTitle: String,
    val emptyLibraryDesc: String,
    val emptyFolderTitle: String,
    val emptyFolderDesc: String,
    val scanFolderHere: String,
    val addFileHere: String,
    val noMatchingVideos: String,
    // Manage Video / Folder
    val manageVideo: String,
    val manageFolder: String,
    val saveChanges: String,
    val saveFolderChanges: String,
    val removeVideoFromFilome: String,
    val removeFolderFromFilome: String,
    val resetProgressLabel: String,
    // Reset History Dialog
    val resetHistoryTitle: String,
    val resetHistoryBody: String,
    val resetAllAction: String,
    // Settings Screen
    val settingsTitle: String,
    val settingsGeneralSection: String,
    val settingsLanguage: String,
    val settingsLanguageNote: String,
    val settingsAppearance: String,
    val themeLight: String,
    val themeDark: String,
    val settingsPlaybackSection: String,
    val settingsDefaultSpeed: String,
    val settingsSeekStep: String,
    val settingsAutoPlayNext: String,
    val settingsAutoPlayNextDesc: String,
    val settingsResumePosition: String,
    val settingsResumePositionDesc: String,
    val settingsAutoOrientation: String,
    val settingsAutoOrientationDesc: String,
    val settingsDefaultAspect: String,
    val settingsSubtitleSection: String,
    val settingsSubFontSize: String,
    val settingsSubOutline: String,
    val settingsSubBgOpacity: String,
    val settingsLibrarySection: String,
    val settingsAboutSection: String,
    val settingsAboutDesc: String,
)

fun stringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.ID -> AppStrings(
        language = AppLanguage.ID,
        navVideos = "Video",
        navHistory = "Histori",
        navServer = "Server",
        folders = "Folder",
        allVideos = "Semua Video",
        list = "Daftar",
        grid = "Grid",
        filterAll = "Semua",
        filterNew = "Baru",
        filterWatching = "Ditonton",
        filterWatched = "Selesai",
        searchPlaceholder = "Cari video...",
        settings = "Pengaturan",
        createEmptyFolder = "+ Buat Folder Kosong",
        createEmptySubfolder = "+ Buat Subfolder Kosong",
        renameOrRemoveFolder = "Kelola Folder Ini",
        viewSortOptions = "Tampilan & Urutan",
        manageSources = "Kelola Sumber Folder",
        rescanLibrary = "Pindai Ulang Pustaka",
        resetWatchHistory = "Reset Histori Tontonan",
        selectAll = "Semua",
        clearSelection = "Batal",
        move = "Pindah",
        remove = "Hapus",
        play = "Putar",
        rootDirectory = "Utama",
        moviesBucketLabel = "Movies & Videos",
        moveHere = "Pindahkan ke Sini",
        moveToRoot = "Pindahkan ke Utama",
        moveToMovies = "Pindahkan ke Movies",
        newFolderShort = "+ Folder",
        noSubfoldersHere = "Tidak ada subfolder di dalam direktori ini. Tekan tombol di bawah untuk memindahkan ke sini.",
        chooseDestinationFolder = "Pilih Direktori Tujuan",
        changeFolderLocation = "Pindahkan ke Folder Lain...",
        cancel = "Batal",
        save = "Simpan",
        apply = "Terapkan",
        delete = "Hapus",
        confirm = "Konfirmasi",
        enabled = "Aktif",
        disabled = "Nonaktif",
        emptyLibraryTitle = "Belum ada video terindeks",
        emptyLibraryDesc = "Pilih folder lokal untuk diputar offline, atau buat folder kosong di FILOME terlebih dulu untuk menyusun seri & season.",
        emptyFolderTitle = "Folder Kosong",
        emptyFolderDesc = "Buat subfolder baru, pindai folder HP langsung masuk ke sini, atau pindahkan folder/video lain ke direktori ini.",
        scanFolderHere = "+ Pindai Folder HP ke Sini",
        addFileHere = "+ File ke Sini",
        noMatchingVideos = "Tidak ada video yang cocok dengan filter.",
        manageVideo = "Kelola Video",
        manageFolder = "Kelola Folder",
        saveChanges = "Simpan Perubahan",
        saveFolderChanges = "Simpan Perubahan Folder",
        removeVideoFromFilome = "Hapus Video dari Akses FILOME",
        removeFolderFromFilome = "Hapus Folder dari Akses FILOME",
        resetProgressLabel = "Reset Progres (Tandai Baru)",
        resetHistoryTitle = "Reset Histori Tontonan?",
        resetHistoryBody = "Yakin ingin mereset semua histori tontonan? Posisi resume akan dihapus dan seluruh video kembali berlabel NEW.",
        resetAllAction = "Reset Semua",
        settingsTitle = "Pengaturan",
        settingsGeneralSection = "UMUM & BAHASA",
        settingsLanguage = "Bahasa Aplikasi",
        settingsLanguageNote = "Tersedia Indonesia & Inggris. Bahasa tambahan akan hadir di major update berikutnya.",
        settingsAppearance = "Tema Tampilan",
        themeLight = "Terang",
        themeDark = "Gelap",
        settingsPlaybackSection = "PEMUTAR VIDEO",
        settingsDefaultSpeed = "Kecepatan Putar Default",
        settingsSeekStep = "Interval Lompat (Skip)",
        settingsAutoPlayNext = "Putar Episode Berikutnya Otomatis",
        settingsAutoPlayNextDesc = "Lanjut otomatis ke video berikutnya di folder saat pemutaran selesai.",
        settingsResumePosition = "Lanjutkan Posisi Terakhir",
        settingsResumePositionDesc = "Otomatis mulai dari menit terakhir yang ditonton (HP ↔ Laptop).",
        settingsAutoOrientation = "Auto-Orientasi Sesuai Video",
        settingsAutoOrientationDesc = "Otomatis landscape untuk video lebar dan portrait untuk video vertikal.",
        settingsDefaultAspect = "Rasio Layar Default",
        settingsSubtitleSection = "SUBTITLE DEFAULT",
        settingsSubFontSize = "Ukuran Font Subtitle",
        settingsSubOutline = "Outline & Bayangan Teks",
        settingsSubBgOpacity = "Transparansi Latar Subtitle",
        settingsLibrarySection = "PUSTAKA & HISTORI",
        settingsAboutSection = "TENTANG FILOME",
        settingsAboutDesc = "FILOME v0.1.1-beta · Personal Local Media Streaming (Zero-Cloud, Direct Play).",
    )

    AppLanguage.EN -> AppStrings(
        language = AppLanguage.EN,
        navVideos = "Videos",
        navHistory = "History",
        navServer = "Server",
        folders = "Folders",
        allVideos = "All Videos",
        list = "List",
        grid = "Grid",
        filterAll = "All",
        filterNew = "New",
        filterWatching = "Watching",
        filterWatched = "Watched",
        searchPlaceholder = "Search videos...",
        settings = "Settings",
        createEmptyFolder = "+ Create Empty Folder",
        createEmptySubfolder = "+ Create Empty Subfolder",
        renameOrRemoveFolder = "Manage This Folder",
        viewSortOptions = "View & Sort Options",
        manageSources = "Manage Folder Sources",
        rescanLibrary = "Rescan Library",
        resetWatchHistory = "Reset Watch History",
        selectAll = "All",
        clearSelection = "Clear",
        move = "Move",
        remove = "Remove",
        play = "Play",
        rootDirectory = "Home",
        moviesBucketLabel = "Movies & Videos",
        moveHere = "Move Here",
        moveToRoot = "Move to Home (Root)",
        moveToMovies = "Move to Movies",
        newFolderShort = "+ Folder",
        noSubfoldersHere = "No subfolders in this directory. Tap the button below to move items here.",
        chooseDestinationFolder = "Choose Destination Directory",
        changeFolderLocation = "Move to Another Folder...",
        cancel = "Cancel",
        save = "Save",
        apply = "Apply",
        delete = "Delete",
        confirm = "Confirm",
        enabled = "On",
        disabled = "Off",
        emptyLibraryTitle = "No videos indexed yet",
        emptyLibraryDesc = "Select a local folder to watch offline, or create empty FILOME folders first to organize series & seasons.",
        emptyFolderTitle = "Empty Folder",
        emptyFolderDesc = "Create a subfolder, scan a phone folder directly here, or move other FILOME folders/videos into this directory.",
        scanFolderHere = "+ Scan Phone Folder Here",
        addFileHere = "+ File Here",
        noMatchingVideos = "No videos match the current filter.",
        manageVideo = "Manage Video",
        manageFolder = "Manage Folder",
        saveChanges = "Save Changes",
        saveFolderChanges = "Save Folder Changes",
        removeVideoFromFilome = "Remove Video from FILOME Access",
        removeFolderFromFilome = "Remove Folder from FILOME Access",
        resetProgressLabel = "Reset Progress (Mark as New)",
        resetHistoryTitle = "Reset Watch History?",
        resetHistoryBody = "Are you sure you want to clear all watch history? Resume positions will be deleted and all videos marked NEW.",
        resetAllAction = "Reset All",
        settingsTitle = "Settings",
        settingsGeneralSection = "GENERAL & LANGUAGE",
        settingsLanguage = "App Language",
        settingsLanguageNote = "English & Indonesian available now. Additional languages coming in the next major update.",
        settingsAppearance = "Appearance",
        themeLight = "Light",
        themeDark = "Dark",
        settingsPlaybackSection = "VIDEO PLAYER",
        settingsDefaultSpeed = "Default Playback Speed",
        settingsSeekStep = "Seek Skip Interval",
        settingsAutoPlayNext = "Auto-Play Next Episode",
        settingsAutoPlayNextDesc = "Automatically advance to the next video in the folder when playback ends.",
        settingsResumePosition = "Resume Last Position",
        settingsResumePositionDesc = "Automatically continue from your last watched timestamp (Phone ↔ Laptop).",
        settingsAutoOrientation = "Auto-Orientation by Video",
        settingsAutoOrientationDesc = "Auto landscape for wide videos and portrait for vertical videos.",
        settingsDefaultAspect = "Default Aspect Ratio",
        settingsSubtitleSection = "SUBTITLE DEFAULTS",
        settingsSubFontSize = "Subtitle Font Size",
        settingsSubOutline = "Text Outline & Shadow",
        settingsSubBgOpacity = "Subtitle Background Opacity",
        settingsLibrarySection = "LIBRARY & HISTORY",
        settingsAboutSection = "ABOUT FILOME",
        settingsAboutDesc = "FILOME v0.1.1-beta · Personal Local Media Streaming (Zero-Cloud, Direct Play).",
    )
}

val LocalAppStrings = staticCompositionLocalOf { stringsFor(AppLanguage.ID) }
