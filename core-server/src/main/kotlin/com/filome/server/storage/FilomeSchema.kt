package com.filome.server.storage

object FilomeSchema {
    const val DATABASE_NAME = "filome.db"
    const val DATABASE_VERSION = 3

    val MIGRATE_V1_TO_V2: List<String> = listOf(
        "ALTER TABLE media ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media ADD COLUMN is_hidden INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media ADD COLUMN title_override TEXT",
        "ALTER TABLE media ADD COLUMN series_override TEXT",
    )

    val MIGRATE_V2_TO_V3: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS virtual_folders (
            path TEXT PRIMARY KEY,
            created_at INTEGER NOT NULL
        )
        """.trimIndent(),
    )

    val CREATE_STATEMENTS: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS saf_roots (
            uri TEXT PRIMARY KEY,
            kind TEXT NOT NULL CHECK (kind IN ('tree', 'document')),
            display_name TEXT NOT NULL,
            added_at INTEGER NOT NULL,
            last_scanned_at INTEGER NOT NULL DEFAULT 0
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS media (
            id TEXT PRIMARY KEY,
            title TEXT NOT NULL,
            file_name TEXT NOT NULL,
            series_name TEXT,
            file_reference TEXT NOT NULL UNIQUE,
            root_uri TEXT NOT NULL,
            duration INTEGER NOT NULL DEFAULT 0 CHECK (duration >= 0),
            file_size INTEGER NOT NULL CHECK (file_size >= 0),
            mime_type TEXT NOT NULL,
            last_modified INTEGER NOT NULL DEFAULT 0,
            sort_order INTEGER NOT NULL DEFAULT 0,
            is_hidden INTEGER NOT NULL DEFAULT 0,
            title_override TEXT,
            series_override TEXT,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS watch_progress (
            id TEXT PRIMARY KEY,
            media_id TEXT NOT NULL UNIQUE REFERENCES media(id) ON DELETE CASCADE,
            position INTEGER NOT NULL DEFAULT 0 CHECK (position >= 0),
            duration INTEGER NOT NULL DEFAULT 0 CHECK (duration >= 0),
            completed INTEGER NOT NULL DEFAULT 0 CHECK (completed IN (0, 1)),
            updated_at INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS devices (
            id TEXT PRIMARY KEY,
            device_name TEXT NOT NULL,
            device_type TEXT NOT NULL,
            auth_token_hash TEXT NOT NULL UNIQUE,
            paired_at INTEGER NOT NULL,
            last_seen INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS playback_sessions (
            id TEXT PRIMARY KEY,
            media_id TEXT NOT NULL REFERENCES media(id) ON DELETE CASCADE,
            device_id TEXT NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
            position INTEGER NOT NULL DEFAULT 0 CHECK (position >= 0),
            status TEXT NOT NULL CHECK (status IN ('playing', 'paused', 'closed')),
            started_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS virtual_folders (
            path TEXT PRIMARY KEY,
            created_at INTEGER NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_media_series_name ON media(series_name)",
        "CREATE INDEX IF NOT EXISTS idx_media_root_uri ON media(root_uri)",
        "CREATE INDEX IF NOT EXISTS idx_watch_progress_media_id ON watch_progress(media_id)",
        "CREATE INDEX IF NOT EXISTS idx_watch_progress_updated_at ON watch_progress(updated_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_playback_sessions_media_id ON playback_sessions(media_id)",
        "CREATE INDEX IF NOT EXISTS idx_playback_sessions_device_id ON playback_sessions(device_id)",
        "CREATE INDEX IF NOT EXISTS idx_playback_sessions_status ON playback_sessions(status)",
    )
}
