import { useMemo, useState } from "react";
import { api } from "../api";
import {
  containerLabel,
  formatBytes,
  formatRemaining,
  formatTime,
  progressPercent,
} from "../format";
import type { WebStrings } from "../i18n";
import type { MediaCatalog, MediaItem, WatchProgress } from "../types";
import { DirectoryPickerModal } from "./DirectoryPickerModal";
import {
  IconClose,
  IconDownload,
  IconExternal,
  IconFolder,
  IconMore,
  IconPlay,
} from "./Icons";
import { MediaThumbnail } from "./MediaThumbnail";

export type ViewMode = "list" | "grid";
export type HierarchyMode = "folders" | "all";
export type SortBy = "order" | "title" | "date" | "size" | "duration";
export type SortDir = "asc" | "desc";
export type StatusFilter = "all" | "new" | "watching" | "watched";

export interface BrowserMetadataFields {
  thumbnail: boolean;
  duration: boolean;
  size: boolean;
  format: boolean;
  date: boolean;
}

export interface BrowserPrefs {
  viewMode: ViewMode;
  hierarchy: HierarchyMode;
  sortBy: SortBy;
  sortDir: SortDir;
  fields: BrowserMetadataFields;
}

export const DEFAULT_BROWSER_PREFS: BrowserPrefs = {
  viewMode: "list",
  hierarchy: "folders",
  sortBy: "order",
  sortDir: "asc",
  fields: {
    thumbnail: true,
    duration: true,
    size: true,
    format: true,
    date: false,
  },
};

const MOVIES_BUCKET_KEY = "__filome_movies__";

/**
 * Feature flag: Web Client saat ini difokuskan murni untuk lanjut nonton (read-only library).
 * Seluruh kode edit direktori/folder/hapus tetap dipertahankan untuk pengembangan berikutnya —
 * ubah ke `true` untuk mengaktifkan kembali manajemen folder & video dari browser.
 */
export const WEB_LIBRARY_EDIT_ENABLED: boolean = false;

function normalizeFolderPath(raw: string | null | undefined): string {
  if (!raw) return "";
  return raw
    .split(/[/\\]/)
    .map((s) => s.trim())
    .filter((s) => s.length > 0 && !s.startsWith("."))
    .join(" / ")
    .slice(0, 120);
}

function parentFolderPath(path: string | null): string | null {
  if (!path || path === MOVIES_BUCKET_KEY) return null;
  const idx = path.lastIndexOf(" / ");
  return idx > 0 ? path.slice(0, idx) : null;
}

function leafFolderName(path: string): string {
  if (path === MOVIES_BUCKET_KEY) return "Movies & Videos";
  const idx = path.lastIndexOf(" / ");
  return idx >= 0 ? path.slice(idx + 3) : path;
}

interface VirtualFolder {
  fullPath: string;
  displayName: string;
  isMoviesBucket: boolean;
  items: MediaItem[];
  subfolderCount: number;
  unwatchedCount: number;
  watchedCount: number;
}

type DirectoryMoveRequest =
  | { kind: "batch"; ids: string[] }
  | { kind: "single"; item: MediaItem; editedTitle: string; editedOrder: number }
  | { kind: "folder"; folder: VirtualFolder; leafName: string };

interface LibraryViewProps {
  catalog: MediaCatalog;
  progressMap: Record<string, WatchProgress>;
  searchQuery: string;
  section: "videos" | "history";
  prefs: BrowserPrefs;
  strings: WebStrings;
  selectedFolder: string | null;
  onSelectFolder: (folder: string | null) => void;
  onChangePrefs: (next: BrowserPrefs) => void;
  onSelectMedia: (item: MediaItem, queue?: MediaItem[]) => void;
  onLibraryMutated: () => void;
  showOptionsModal: boolean;
  onCloseOptionsModal: () => void;
}

export function LibraryView({
  catalog,
  progressMap,
  searchQuery,
  section,
  prefs,
  strings,
  selectedFolder,
  onSelectFolder,
  onChangePrefs,
  onSelectMedia,
  onLibraryMutated,
  showOptionsModal,
  onCloseOptionsModal,
}: LibraryViewProps) {
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("all");
  const [multiSelect, setMultiSelect] = useState(false);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [inspectItem, setInspectItem] = useState<MediaItem | null>(null);
  const [editTitle, setEditTitle] = useState("");
  const [editOrder, setEditOrder] = useState(0);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [manageFolder, setManageFolder] = useState<VirtualFolder | null>(null);
  const [folderLeafName, setFolderLeafName] = useState("");
  const [confirmDeleteFolder, setConfirmDeleteFolder] = useState(false);
  const [showCreateFolder, setShowCreateFolder] = useState(false);
  const [createFolderLeaf, setCreateFolderLeaf] = useState("");
  const [createFolderParent, setCreateFolderParent] = useState("");
  const [confirmBulkDelete, setConfirmBulkDelete] = useState(false);
  const [directoryMoveRequest, setDirectoryMoveRequest] = useState<DirectoryMoveRequest | null>(null);
  const [mutating, setMutating] = useState(false);
  const [mutateError, setMutateError] = useState<string | null>(null);
  const [draftPrefs, setDraftPrefs] = useState<BrowserPrefs>(prefs);

  function openInspect(item: MediaItem) {
    setInspectItem(item);
    setEditTitle(item.title);
    setEditOrder(item.sortOrder ?? 0);
    setConfirmDelete(false);
    setMutateError(null);
  }

  function openManageFolder(folder: VirtualFolder) {
    setManageFolder(folder);
    setFolderLeafName(folder.displayName);
    setConfirmDeleteFolder(false);
    setMutateError(null);
  }

  function openCreateFolder() {
    setCreateFolderLeaf("");
    setCreateFolderParent(
      selectedFolder && selectedFolder !== MOVIES_BUCKET_KEY ? selectedFolder : "",
    );
    setMutateError(null);
    setShowCreateFolder(true);
  }

  const query = searchQuery.trim().toLowerCase();

  // Include every folder path (media + empty virtual folders) + intermediate parent folder paths
  const existingFolderNames = useMemo(() => {
    const set = new Set<string>();
    const addWithAncestors = (raw: string | null | undefined) => {
      const norm = normalizeFolderPath(raw);
      if (!norm) return;
      const parts = norm.split(" / ");
      for (let i = 1; i <= parts.length; i++) {
        set.add(parts.slice(0, i).join(" / "));
      }
    };
    for (const item of catalog.items) addWithAncestors(item.seriesName);
    for (const vf of catalog.folders ?? []) addWithAncestors(vf);
    return Array.from(set).sort((a, b) =>
      a.localeCompare(b, undefined, { numeric: true, sensitivity: "base" }),
    );
  }, [catalog.items, catalog.folders]);

  const isFilteredFlatMode =
    section === "history" ||
    Boolean(query) ||
    statusFilter !== "all" ||
    (!selectedFolder && prefs.hierarchy === "all");

  // Hierarchical child folders at current selectedFolder depth (merges media + empty virtual folders)
  const childFolders = useMemo<VirtualFolder[]>(() => {
    if (isFilteredFlatMode || selectedFolder === MOVIES_BUCKET_KEY) {
      return [];
    }
    const grouped = new Map<string, MediaItem[]>();
    const subMap = new Map<string, Set<string>>();
    const prefix = selectedFolder ? `${selectedFolder} / ` : null;

    const registerPath = (rawPath: string | null | undefined, item: MediaItem | null) => {
      const norm = normalizeFolderPath(rawPath);
      if (!norm) return;
      let remainder: string;
      if (!prefix) {
        remainder = norm;
      } else if (norm.startsWith(prefix)) {
        remainder = norm.slice(prefix.length);
      } else {
        return;
      }
      const sepIdx = remainder.indexOf(" / ");
      const childSeg = sepIdx >= 0 ? remainder.slice(0, sepIdx) : remainder;
      const childFull = selectedFolder ? `${selectedFolder} / ${childSeg}` : childSeg;
      const bucket = grouped.get(childFull) ?? [];
      if (item) bucket.push(item);
      grouped.set(childFull, bucket);
      if (sepIdx >= 0) {
        const deeper = remainder.slice(sepIdx + 3);
        const subSeg = deeper.split(" / ")[0];
        const subs = subMap.get(childFull) ?? new Set<string>();
        subs.add(subSeg);
        subMap.set(childFull, subs);
      }
    };

    for (const item of catalog.items) registerPath(item.seriesName, item);
    for (const vf of catalog.folders ?? []) registerPath(vf, null);

    const list: VirtualFolder[] = Array.from(grouped.entries())
      .sort(([a], [b]) =>
        leafFolderName(a).localeCompare(leafFolderName(b), undefined, {
          numeric: true,
          sensitivity: "base",
        }),
      )
      .map(([fullPath, items]) => ({
        fullPath,
        displayName: leafFolderName(fullPath),
        isMoviesBucket: false,
        items,
        subfolderCount: subMap.get(fullPath)?.size ?? 0,
        watchedCount: items.filter((ep) => progressMap[ep.id]?.completed).length,
        unwatchedCount: items.filter((ep) => !progressMap[ep.id]).length,
      }));

    if (!selectedFolder && catalog.movies.length > 0) {
      list.push({
        fullPath: MOVIES_BUCKET_KEY,
        displayName: "Movies & Videos",
        isMoviesBucket: true,
        items: catalog.movies,
        subfolderCount: 0,
        watchedCount: catalog.movies.filter((m) => progressMap[m.id]?.completed).length,
        unwatchedCount: catalog.movies.filter((m) => !progressMap[m.id]).length,
      });
    }
    return list;
  }, [catalog.items, catalog.movies, catalog.folders, progressMap, selectedFolder, isFilteredFlatMode]);

  const activeFolderObj = useMemo<VirtualFolder | null>(() => {
    if (!selectedFolder) return null;
    if (selectedFolder === MOVIES_BUCKET_KEY) {
      if (catalog.movies.length === 0) return null;
      return {
        fullPath: MOVIES_BUCKET_KEY,
        displayName: "Movies & Videos",
        isMoviesBucket: true,
        items: catalog.movies,
        subfolderCount: 0,
        watchedCount: catalog.movies.filter((m) => progressMap[m.id]?.completed).length,
        unwatchedCount: catalog.movies.filter((m) => !progressMap[m.id]).length,
      };
    }
    const scoped = catalog.items.filter((it) => {
      const norm = normalizeFolderPath(it.seriesName);
      return norm === selectedFolder || norm.startsWith(`${selectedFolder} / `);
    });
    if (scoped.length === 0 && !existingFolderNames.includes(selectedFolder)) return null;
    return {
      fullPath: selectedFolder,
      displayName: leafFolderName(selectedFolder),
      isMoviesBucket: false,
      items: scoped,
      subfolderCount: childFolders.length,
      watchedCount: scoped.filter((ep) => progressMap[ep.id]?.completed).length,
      unwatchedCount: scoped.filter((ep) => !progressMap[ep.id]).length,
    };
  }, [selectedFolder, catalog.items, catalog.movies, existingFolderNames, progressMap, childFolders.length]);

  const sortItems = useMemo(() => {
    return (items: MediaItem[]): MediaItem[] => {
      const dir = prefs.sortDir === "asc" ? 1 : -1;
      return [...items].sort((a, b) => {
        switch (prefs.sortBy) {
          case "order": {
            const ord = ((a.sortOrder ?? 0) - (b.sortOrder ?? 0)) * dir;
            if (ord !== 0) return ord;
            return a.title.localeCompare(b.title, undefined, { numeric: true, sensitivity: "base" }) * dir;
          }
          case "date":
            return (a.lastModifiedMs - b.lastModifiedMs) * dir;
          case "size":
            return (a.fileSize - b.fileSize) * dir;
          case "duration": {
            const da = progressMap[a.id]?.durationMs || a.durationMs;
            const db = progressMap[b.id]?.durationMs || b.durationMs;
            return (da - db) * dir;
          }
          case "title":
          default:
            return a.title.localeCompare(b.title, undefined, { numeric: true, sensitivity: "base" }) * dir;
        }
      });
    };
  }, [prefs.sortBy, prefs.sortDir, progressMap]);

  const visibleVideos = useMemo<MediaItem[]>(() => {
    if (section === "history") {
      const byId = new Map(catalog.items.map((i) => [i.id, i]));
      const recent = Object.values(progressMap)
        .filter((p) => p.positionMs > 0 && byId.has(p.mediaId))
        .sort((a, b) => b.updatedAt - a.updatedAt)
        .map((p) => byId.get(p.mediaId)!);
      return query
        ? recent.filter(
            (it) =>
              it.title.toLowerCase().includes(query) ||
              (it.seriesName ?? "").toLowerCase().includes(query),
          )
        : recent;
    }

    let source: MediaItem[];
    if (selectedFolder === MOVIES_BUCKET_KEY) {
      source = catalog.movies;
    } else if (!selectedFolder && !isFilteredFlatMode) {
      source = [];
    } else if (!selectedFolder) {
      source = catalog.items;
    } else if (isFilteredFlatMode) {
      source = catalog.items.filter((it) => {
        const norm = normalizeFolderPath(it.seriesName);
        return norm === selectedFolder || norm.startsWith(`${selectedFolder} / `);
      });
    } else {
      source = catalog.items.filter((it) => normalizeFolderPath(it.seriesName) === selectedFolder);
    }
    const filtered = query
      ? source.filter(
          (it) =>
            it.title.toLowerCase().includes(query) ||
            (it.seriesName ?? "").toLowerCase().includes(query),
        )
      : source;
    const statusScoped = filtered.filter((it) => {
      const p = progressMap[it.id];
      if (statusFilter === "new") return !p;
      if (statusFilter === "watching") return Boolean(p && p.positionMs > 0 && !p.completed);
      if (statusFilter === "watched") return Boolean(p && p.completed);
      return true;
    });
    return sortItems(statusScoped);
  }, [section, catalog.items, catalog.movies, progressMap, selectedFolder, isFilteredFlatMode, query, statusFilter, sortItems]);

  function toggleSelect(id: string) {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  function exitMultiSelect() {
    setMultiSelect(false);
    setSelectedIds(new Set());
  }

  function handlePlaySelected() {
    const queue = visibleVideos.filter((v) => selectedIds.has(v.id));
    if (queue.length > 0) {
      exitMultiSelect();
      onSelectMedia(queue[0], queue);
    }
  }

  if (catalog.total === 0 && (catalog.folders?.length ?? 0) === 0 && (!WEB_LIBRARY_EDIT_ENABLED || !showCreateFolder)) {
    return (
      <div className="empty-state">
        <h2>{strings.emptyLibraryTitle}</h2>
        <p style={{ margin: 0 }}>
          {WEB_LIBRARY_EDIT_ENABLED
            ? strings.emptyLibraryDesc
            : strings.language === "id"
              ? "Buka aplikasi FILOME di HP Android untuk memindai dan mengatur folder video Anda."
              : "Open the FILOME app on Android to scan and organize your video folders."}
        </p>
        {WEB_LIBRARY_EDIT_ENABLED && (
          <div style={{ marginTop: 14 }}>
            <button type="button" className="btn btn-primary" onClick={openCreateFolder}>
              {strings.createEmptyFolder}
            </button>
          </div>
        )}
      </div>
    );
  }

  return (
    <>
      {multiSelect && (
        <div className="multiselect-bar">
          <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
            <button
              className="btn"
              onClick={exitMultiSelect}
              aria-label="Exit selection"
              style={{ padding: "0 8px" }}
            >
              <IconClose size={15} />
            </button>
            <strong className="mono-time">
              {selectedIds.size} {strings.selected}
            </strong>
          </div>
          <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
            <button
              className="btn"
              onClick={() => {
                if (selectedIds.size === visibleVideos.length) {
                  setSelectedIds(new Set());
                } else {
                  setSelectedIds(new Set(visibleVideos.map((v) => v.id)));
                }
              }}
            >
              {selectedIds.size === visibleVideos.length ? strings.clear : strings.selectAll}
            </button>
            {WEB_LIBRARY_EDIT_ENABLED && (
              <>
                <button
                  className="btn"
                  disabled={selectedIds.size === 0 || mutating}
                  onClick={() => {
                    setDirectoryMoveRequest({ kind: "batch", ids: Array.from(selectedIds) });
                  }}
                >
                  {strings.move} ({selectedIds.size})
                </button>
                <button
                  className="btn btn-danger"
                  disabled={selectedIds.size === 0 || mutating}
                  onClick={() => setConfirmBulkDelete(true)}
                >
                  {strings.remove} ({selectedIds.size})
                </button>
              </>
            )}
            <button
              className="btn btn-primary"
              disabled={selectedIds.size === 0}
              onClick={handlePlaySelected}
            >
              <IconPlay size={14} />
              {strings.playQueue}
            </button>
          </div>
        </div>
      )}

      {/* Sub-header Utility Strip */}
      <div className="sub-toolbar">
        <div className="sub-toolbar-left">
          {section === "videos" && !selectedFolder && (
            <div className="nav-pill-group" role="tablist" aria-label="Browse hierarchy">
              <button
                type="button"
                className={prefs.hierarchy === "folders" ? "nav-pill-btn active" : "nav-pill-btn"}
                onClick={() => onChangePrefs({ ...prefs, hierarchy: "folders" })}
              >
                {strings.folders}
              </button>
              <button
                type="button"
                className={prefs.hierarchy === "all" ? "nav-pill-btn active" : "nav-pill-btn"}
                onClick={() => onChangePrefs({ ...prefs, hierarchy: "all" })}
              >
                {strings.allVideos}
              </button>
            </div>
          )}

          {section === "videos" && (
            <div className="nav-pill-group" role="tablist" aria-label="Filter by watch status">
              {(
                [
                  ["all", strings.filterAll],
                  ["new", strings.filterNew],
                  ["watching", strings.filterWatching],
                  ["watched", strings.filterWatched],
                ] as const
              ).map(([st, label]) => (
                <button
                  key={st}
                  type="button"
                  className={statusFilter === st ? "nav-pill-btn active" : "nav-pill-btn"}
                  onClick={() => setStatusFilter(st)}
                >
                  {label}
                </button>
              ))}
            </div>
          )}

          <span className="section-meta mono-time">
            {[
              childFolders.length > 0 ? `${childFolders.length} folders` : null,
              visibleVideos.length > 0 || childFolders.length === 0
                ? `${visibleVideos.length} videos`
                : `${selectedFolder ? activeFolderObj?.items.length ?? 0 : catalog.total} videos`,
            ]
              .filter(Boolean)
              .join(" · ")}
          </span>
        </div>

        <div className="sub-toolbar-right">
          {WEB_LIBRARY_EDIT_ENABLED && section === "videos" && selectedFolder !== MOVIES_BUCKET_KEY && (
            <button
              type="button"
              className="btn"
              style={{ height: 32, fontSize: 13 }}
              onClick={openCreateFolder}
            >
              {selectedFolder ? strings.newSubfolder : strings.newFolder}
            </button>
          )}
          {WEB_LIBRARY_EDIT_ENABLED && activeFolderObj && (
            <button
              type="button"
              className="btn"
              style={{ height: 32, fontSize: 13 }}
              onClick={() => openManageFolder(activeFolderObj)}
            >
              {strings.manageFolder}
            </button>
          )}
          {visibleVideos.length > 0 && (
            <button
              type="button"
              className="btn"
              style={{ height: 32, fontSize: 13 }}
              onClick={() => {
                if (multiSelect) exitMultiSelect();
                else setMultiSelect(true);
              }}
            >
              {multiSelect ? strings.done : strings.select}
            </button>
          )}
        </div>
      </div>

      {/* Nested Folders + Direct Videos (Supports Subfolders + Mixed Content at Any Depth) */}
      {childFolders.length === 0 && visibleVideos.length === 0 ? (
        selectedFolder && selectedFolder !== MOVIES_BUCKET_KEY && !isFilteredFlatMode ? (
          <div className="empty-state">
            <h2>{strings.emptyFolderTitle}</h2>
            <p style={{ margin: 0 }}>
              {WEB_LIBRARY_EDIT_ENABLED ? (
                <>
                  <strong>{selectedFolder}</strong> {strings.emptyFolderDesc}
                </>
              ) : strings.language === "id" ? (
                <>
                  <strong>{selectedFolder}</strong> belum berisi video. Tambahkan atau atur isi folder dari aplikasi Android FILOME.
                </>
              ) : (
                <>
                  <strong>{selectedFolder}</strong> has no videos yet. Add or organize videos from the Android FILOME app.
                </>
              )}
            </p>
            {WEB_LIBRARY_EDIT_ENABLED && (
              <div style={{ marginTop: 14 }}>
                <button type="button" className="btn btn-primary" onClick={openCreateFolder}>
                  {strings.createEmptySubfolder}
                </button>
              </div>
            )}
          </div>
        ) : (
          <div className="empty-state">
            <h2>{section === "history" ? strings.noHistoryTitle : strings.noMatchingTitle}</h2>
            <p style={{ margin: 0 }}>
              {section === "history" ? strings.noHistoryDesc : `"${searchQuery}"`}
            </p>
          </div>
        )
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 18 }}>
          {childFolders.length > 0 &&
            (prefs.viewMode === "list" ? (
              <div className="folder-list">
                {childFolders.map((folder) => (
                  <div
                    key={`folder:${folder.fullPath}`}
                    className="folder-row"
                    role="button"
                    tabIndex={0}
                    onClick={() => onSelectFolder(folder.fullPath)}
                    onKeyDown={(e) => {
                      if (e.key === "Enter" || e.key === " ") {
                        e.preventDefault();
                        onSelectFolder(folder.fullPath);
                      }
                    }}
                  >
                    <div className="folder-tile">
                      <IconFolder size={22} />
                      {folder.unwatchedCount > 0 && <span className="folder-unread-dot" />}
                    </div>
                    <div className="folder-info">
                      <div style={{ display: "flex", alignItems: "center", gap: 8, flexWrap: "wrap" }}>
                        <h3 className="item-title">{folder.displayName}</h3>
                        {folder.unwatchedCount > 0 && (
                          <span className="badge-pill badge-pill-new">
                            {folder.unwatchedCount} NEW
                          </span>
                        )}
                      </div>
                      <p className="item-sub">
                        {folder.subfolderCount > 0 ? `${folder.subfolderCount} folders · ` : ""}
                        {folder.items.length} videos · {folder.watchedCount} watched
                      </p>
                    </div>
                    {WEB_LIBRARY_EDIT_ENABLED && (
                      <button
                        type="button"
                        className="btn-icon btn-icon-ghost"
                        aria-label="Manage folder"
                        title="Rename, move into parent folder, or remove from FILOME"
                        onClick={(e) => {
                          e.stopPropagation();
                          openManageFolder(folder);
                        }}
                      >
                        <IconMore size={16} />
                      </button>
                    )}
                  </div>
                ))}
              </div>
            ) : (
              <div className="folder-grid">
                {childFolders.map((folder) => (
                  <div
                    key={`folder:${folder.fullPath}`}
                    className="folder-card"
                    role="button"
                    tabIndex={0}
                    onClick={() => onSelectFolder(folder.fullPath)}
                    onKeyDown={(e) => {
                      if (e.key === "Enter" || e.key === " ") {
                        e.preventDefault();
                        onSelectFolder(folder.fullPath);
                      }
                    }}
                  >
                    {WEB_LIBRARY_EDIT_ENABLED && (
                      <button
                        type="button"
                        className="btn-icon btn-icon-ghost folder-card-more"
                        style={{ width: 28, height: 28 }}
                        aria-label="Manage folder"
                        title="Rename, move into parent folder, or remove from FILOME"
                        onClick={(e) => {
                          e.stopPropagation();
                          openManageFolder(folder);
                        }}
                      >
                        <IconMore size={15} />
                      </button>
                    )}
                    <div className="folder-tile">
                      <IconFolder size={26} />
                      {folder.unwatchedCount > 0 && <span className="folder-unread-dot" />}
                    </div>
                    <h3 className="item-title">{folder.displayName}</h3>
                    <span className="item-sub mono-time">
                      {folder.subfolderCount > 0
                        ? `${folder.subfolderCount} folders · ${folder.items.length} videos`
                        : `${folder.items.length} videos`}
                    </span>
                  </div>
                ))}
              </div>
            ))}

          {visibleVideos.length > 0 &&
            (prefs.viewMode === "list" ? (
              /* Video List Mode (Rebuilt from list_row_media.xml) */
              <div className="video-list">
                {visibleVideos.map((item) => {
                  const prog = progressMap[item.id];
                  const dur = prog?.durationMs || item.durationMs;
                  const pct = prog ? progressPercent(prog.positionMs, dur) : 0;
                  const remain = prog && !prog.completed ? formatRemaining(prog.positionMs, dur) : "";
                  const isSelected = selectedIds.has(item.id);
                  const isNew = !prog;
                  return (
                    <div
                      key={item.id}
                      className={isSelected ? "video-row selected" : "video-row"}
                      onClick={() => {
                        if (multiSelect) toggleSelect(item.id);
                        else onSelectMedia(item, visibleVideos);
                      }}
                    >
                      {prefs.fields.thumbnail && (
                        <MediaThumbnail
                          mediaId={item.id}
                          alt={item.title}
                          durationText={prefs.fields.duration && dur > 0 ? formatTime(dur) : undefined}
                          hasSubtitles={(item.codecInfo?.embeddedSubtitleCount ?? 0) > 0}
                          progressPct={pct}
                          completed={Boolean(prog?.completed)}
                          isNew={isNew}
                          listMode
                          selectable={multiSelect}
                          selected={isSelected}
                        />
                      )}

                      <div className="video-row-main">
                        <h3 className="item-title">{item.title}</h3>
                        <p className="item-sub">
                          {prog && prog.positionMs > 0 && !prog.completed ? (
                            <>
                              Resume at <strong className="mono-time">{formatTime(prog.positionMs)}</strong>
                              {remain ? ` (${remain})` : ""}
                              {item.seriesName ? ` · /${item.seriesName}` : ""}
                            </>
                          ) : (
                            <>
                              {item.seriesName ? `/${item.seriesName}` : "Local Media"}
                              {prog?.completed ? " · Watched" : ""}
                            </>
                          )}
                        </p>

                        <div className="chip-wrap">
                          {prefs.fields.format && (
                            <span className="badge-pill mono-time">
                              {containerLabel(item.fileName, item.mimeType)}
                            </span>
                          )}
                          {prefs.fields.size && (
                            <span className="badge-pill mono-time">{formatBytes(item.fileSize)}</span>
                          )}
                          {prefs.fields.date && item.lastModifiedMs > 0 && (
                            <span className="badge-pill mono-time">
                              {new Date(item.lastModifiedMs).toLocaleDateString()}
                            </span>
                          )}
                          {prog && !prog.completed && pct > 0 && (
                            <span className="badge-pill mono-time">{pct}%</span>
                          )}
                        </div>
                      </div>

                      <button
                        type="button"
                        className="btn-icon btn-icon-ghost"
                        aria-label="Video details"
                        onClick={(e) => {
                          e.stopPropagation();
                          openInspect(item);
                        }}
                      >
                        <IconMore size={16} />
                      </button>
                    </div>
                  );
                })}
              </div>
            ) : (
              /* Video Grid Mode (Rebuilt from list_grid_media.xml) */
              <div className="video-grid">
                {visibleVideos.map((item) => {
                  const prog = progressMap[item.id];
                  const dur = prog?.durationMs || item.durationMs;
                  const pct = prog ? progressPercent(prog.positionMs, dur) : 0;
                  const isSelected = selectedIds.has(item.id);
                  const isNew = !prog;
                  return (
                    <div
                      key={item.id}
                      className={isSelected ? "grid-card selected" : "grid-card"}
                      onClick={() => {
                        if (multiSelect) toggleSelect(item.id);
                        else onSelectMedia(item, visibleVideos);
                      }}
                    >
                      {prefs.fields.thumbnail && (
                        <MediaThumbnail
                          mediaId={item.id}
                          alt={item.title}
                          durationText={prefs.fields.duration && dur > 0 ? formatTime(dur) : undefined}
                          hasSubtitles={(item.codecInfo?.embeddedSubtitleCount ?? 0) > 0}
                          progressPct={pct}
                          completed={Boolean(prog?.completed)}
                          isNew={isNew}
                          selectable={multiSelect}
                          selected={isSelected}
                        />
                      )}
                      <div className="grid-card-footer">
                        <div className="grid-card-top">
                          <h3 className="grid-card-title">{item.title}</h3>
                          <button
                            type="button"
                            className="btn-icon btn-icon-ghost"
                            style={{ width: 28, height: 28 }}
                            aria-label="Video details"
                            onClick={(e) => {
                              e.stopPropagation();
                              openInspect(item);
                            }}
                          >
                            <IconMore size={15} />
                          </button>
                        </div>
                        <span className="item-sub mono-time">
                          {[
                            prefs.fields.format ? containerLabel(item.fileName, item.mimeType) : null,
                            prefs.fields.size ? formatBytes(item.fileSize) : null,
                            prog && prog.positionMs > 0 && !prog.completed
                              ? `Resume ${formatTime(prog.positionMs)}`
                              : null,
                          ]
                            .filter(Boolean)
                            .join(" · ")}
                        </span>
                      </div>
                    </div>
                  );
                })}
              </div>
            ))}
        </div>
      )}

      {/* View & Sort Options Modal (Rebuilt from dialog_options_menu.xml) */}
      {showOptionsModal && (
        <div
          className="modal-backdrop"
          onClick={() => {
            setDraftPrefs(prefs);
            onCloseOptionsModal();
          }}
        >
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h2 className="modal-title">View &amp; Sort Options</h2>
              <button className="btn-icon" onClick={onCloseOptionsModal} aria-label="Close">
                <IconClose size={16} />
              </button>
            </div>

            <div className="modal-section">
              <span className="modal-label">Layout</span>
              <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
                <div className="nav-pill-group">
                  <button
                    type="button"
                    className={draftPrefs.viewMode === "list" ? "nav-pill-btn active" : "nav-pill-btn"}
                    onClick={() => setDraftPrefs({ ...draftPrefs, viewMode: "list" })}
                  >
                    List
                  </button>
                  <button
                    type="button"
                    className={draftPrefs.viewMode === "grid" ? "nav-pill-btn active" : "nav-pill-btn"}
                    onClick={() => setDraftPrefs({ ...draftPrefs, viewMode: "grid" })}
                  >
                    Grid
                  </button>
                </div>
                <div className="nav-pill-group">
                  <button
                    type="button"
                    className={draftPrefs.hierarchy === "folders" ? "nav-pill-btn active" : "nav-pill-btn"}
                    onClick={() => setDraftPrefs({ ...draftPrefs, hierarchy: "folders" })}
                  >
                    Folders
                  </button>
                  <button
                    type="button"
                    className={draftPrefs.hierarchy === "all" ? "nav-pill-btn active" : "nav-pill-btn"}
                    onClick={() => setDraftPrefs({ ...draftPrefs, hierarchy: "all" })}
                  >
                    All Files
                  </button>
                </div>
              </div>
            </div>

            <div className="modal-section">
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                <span className="modal-label">Sort By</span>
                <div className="nav-pill-group">
                  <button
                    type="button"
                    className={draftPrefs.sortDir === "asc" ? "nav-pill-btn active" : "nav-pill-btn"}
                    onClick={() => setDraftPrefs({ ...draftPrefs, sortDir: "asc" })}
                  >
                    Asc
                  </button>
                  <button
                    type="button"
                    className={draftPrefs.sortDir === "desc" ? "nav-pill-btn active" : "nav-pill-btn"}
                    onClick={() => setDraftPrefs({ ...draftPrefs, sortDir: "desc" })}
                  >
                    Desc
                  </button>
                </div>
              </div>

              {(["order", "title", "date", "size", "duration"] as SortBy[]).map((key) => (
                <button
                  key={key}
                  type="button"
                  className={draftPrefs.sortBy === key ? "option-row active" : "option-row"}
                  onClick={() => setDraftPrefs({ ...draftPrefs, sortBy: key })}
                >
                  <span style={{ textTransform: "capitalize" }}>
                    {key === "order" ? "Custom Order / Natural" : key}
                  </span>
                  <span>{draftPrefs.sortBy === key ? "●" : "○"}</span>
                </button>
              ))}
            </div>

            <div className="modal-section">
              <span className="modal-label">Metadata Fields</span>
              <div className="chip-wrap">
                {(
                  [
                    ["thumbnail", "Thumbnail"],
                    ["duration", "Duration"],
                    ["size", "Size"],
                    ["format", "Format"],
                    ["date", "Date"],
                  ] as const
                ).map(([field, label]) => {
                  const active = draftPrefs.fields[field];
                  return (
                    <button
                      key={field}
                      type="button"
                      className={active ? "btn btn-primary" : "btn"}
                      style={{ height: 30, fontSize: 12, padding: "0 10px" }}
                      onClick={() =>
                        setDraftPrefs({
                          ...draftPrefs,
                          fields: { ...draftPrefs.fields, [field]: !active },
                        })
                      }
                    >
                      {label}
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="modal-footer">
              <button
                type="button"
                className="btn"
                onClick={() => {
                  setDraftPrefs(prefs);
                  onCloseOptionsModal();
                }}
              >
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => {
                  onChangePrefs(draftPrefs);
                  onCloseOptionsModal();
                }}
              >
                Apply
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Video Properties & CRUD Modal (Rename / Interactive Directory Move / Order / Reset Progress / Delete) */}
      {inspectItem && (() => {
        const currentFolderPath = normalizeFolderPath(inspectItem.seriesName) || null;
        return (
        <div className="modal-backdrop" onClick={() => setInspectItem(null)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h2 className="modal-title" style={{ fontSize: 16 }}>
                {WEB_LIBRARY_EDIT_ENABLED
                  ? strings.manageVideo
                  : strings.language === "id"
                    ? "Detail Video"
                    : "Video Details"}
              </h2>
              <button className="btn-icon" onClick={() => setInspectItem(null)} aria-label="Close">
                <IconClose size={16} />
              </button>
            </div>

            {mutateError && <div className="error-box">{mutateError}</div>}

            <div style={{ display: "flex", flexDirection: "column", gap: 12 }}>
              {WEB_LIBRARY_EDIT_ENABLED ? (
                <>
                  <div className="field">
                    <label htmlFor="edit-video-title">{strings.videoTitle}</label>
                    <input
                      id="edit-video-title"
                      type="text"
                      maxLength={200}
                      value={editTitle}
                      onChange={(e) => setEditTitle(e.target.value)}
                    />
                  </div>

                  <div className="field">
                    <label>{strings.filomeFolder}</label>
                    <div
                      style={{
                        display: "flex",
                        alignItems: "center",
                        justifyContent: "space-between",
                        gap: 10,
                        padding: "8px 10px",
                        borderRadius: "var(--radius-md)",
                        border: "1px solid var(--border-hairline)",
                        background: "var(--bg-surface-card)",
                      }}
                    >
                      <div style={{ display: "flex", alignItems: "center", gap: 8, minWidth: 0 }}>
                        <IconFolder size={16} style={{ flexShrink: 0, color: "var(--text-muted)" }} />
                        <span
                          style={{
                            fontSize: 13,
                            fontWeight: 500,
                            overflow: "hidden",
                            textOverflow: "ellipsis",
                            whiteSpace: "nowrap",
                          }}
                        >
                          {currentFolderPath ?? strings.moviesBucket}
                        </span>
                      </div>
                      <button
                        type="button"
                        className="btn"
                        style={{ height: 30, fontSize: 12, padding: "0 10px", flexShrink: 0 }}
                        onClick={() => {
                          const target = inspectItem;
                          const pendingTitle = editTitle.trim() || target.title;
                          const pendingOrder = editOrder;
                          setInspectItem(null);
                          setDirectoryMoveRequest({
                            kind: "single",
                            item: target,
                            editedTitle: pendingTitle,
                            editedOrder: pendingOrder,
                          });
                        }}
                      >
                        {strings.changeFolderLocation}
                      </button>
                    </div>
                    <span style={{ fontSize: 12, color: "var(--text-muted)" }}>
                      {strings.filomeFolderHint}
                    </span>
                  </div>

                  <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 10 }}>
                    <span className="modal-label">{strings.sortOrderHint}</span>
                    <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
                      <button
                        type="button"
                        className="btn"
                        style={{ height: 30, padding: "0 10px" }}
                        onClick={() => setEditOrder((n) => n - 1)}
                      >
                        ▲
                      </button>
                      <span className="badge-pill mono-time">{editOrder}</span>
                      <button
                        type="button"
                        className="btn"
                        style={{ height: 30, padding: "0 10px" }}
                        onClick={() => setEditOrder((n) => n + 1)}
                      >
                        ▼
                      </button>
                    </div>
                  </div>
                </>
              ) : (
                <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
                  <div style={{ fontWeight: 600, fontSize: 15, color: "var(--text-ink)" }}>
                    {inspectItem.title}
                  </div>
                  <div style={{ display: "flex", alignItems: "center", gap: 6, color: "var(--text-muted)", fontSize: 13 }}>
                    <IconFolder size={14} />
                    <span>{currentFolderPath ?? strings.moviesBucket}</span>
                  </div>
                </div>
              )}

              <div>
                <div className="modal-label">File Info</div>
                <div className="mono-time" style={{ fontSize: 12, wordBreak: "break-all", color: "var(--text-muted)" }}>
                  {inspectItem.fileName}
                </div>
                <div className="chip-wrap" style={{ marginTop: 6 }}>
                  <span className="badge-pill mono-time">
                    {containerLabel(inspectItem.fileName, inspectItem.mimeType)}
                  </span>
                  <span className="badge-pill mono-time">{formatBytes(inspectItem.fileSize)}</span>
                  {progressMap[inspectItem.id] && (
                    <span className="badge-pill mono-time">
                      {progressMap[inspectItem.id].completed
                        ? strings.filterWatched
                        : `Resume ${formatTime(progressMap[inspectItem.id].positionMs)}`}
                    </span>
                  )}
                </div>
              </div>

              {WEB_LIBRARY_EDIT_ENABLED && (
                <>
                  <div style={{ display: "flex", gap: 8, flexWrap: "wrap", paddingTop: 4 }}>
                    <button
                      type="button"
                      className="btn btn-primary"
                      disabled={mutating || !editTitle.trim()}
                      onClick={async () => {
                        setMutating(true);
                        setMutateError(null);
                        try {
                          await api.updateMedia(inspectItem.id, {
                            title: editTitle.trim(),
                            seriesName: currentFolderPath || undefined,
                            clearSeries: !currentFolderPath,
                            sortOrder: editOrder,
                          });
                          setInspectItem(null);
                          onLibraryMutated();
                        } catch {
                          setMutateError("Failed to update video metadata.");
                        } finally {
                          setMutating(false);
                        }
                      }}
                    >
                      {mutating ? strings.saving : strings.saveChanges}
                    </button>

                    {progressMap[inspectItem.id] && (
                      <button
                        type="button"
                        className="btn"
                        disabled={mutating}
                        onClick={async () => {
                          setMutating(true);
                          try {
                            await api.resetMediaProgress(inspectItem.id);
                            setInspectItem(null);
                            onLibraryMutated();
                          } finally {
                            setMutating(false);
                          }
                        }}
                      >
                        {strings.markAsNew}
                      </button>
                    )}
                  </div>

                  <div style={{ borderTop: "1px solid var(--border-hairline)", paddingTop: 10 }}>
                    {!confirmDelete ? (
                      <button
                        type="button"
                        className="btn btn-danger"
                        onClick={() => setConfirmDelete(true)}
                      >
                        {strings.removeFromFilome}
                      </button>
                    ) : (
                      <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                        <span style={{ fontSize: 12, color: "var(--color-error)" }}>
                          {strings.language === "id"
                            ? `Hapus "${inspectItem.title}" dari akses FILOME? File asli di penyimpanan HP tetap aman dan tidak dihapus.`
                            : `Remove "${inspectItem.title}" from FILOME access? The original file on your phone stays safe.`}
                        </span>
                        <div style={{ display: "flex", gap: 8 }}>
                          <button type="button" className="btn" onClick={() => setConfirmDelete(false)}>
                            {strings.cancel}
                          </button>
                          <button
                            type="button"
                            className="btn btn-danger"
                            disabled={mutating}
                            onClick={async () => {
                              setMutating(true);
                              try {
                                await api.deleteMedia(inspectItem.id);
                                setInspectItem(null);
                                onLibraryMutated();
                              } catch {
                                setMutateError("Failed to remove video from FILOME.");
                              } finally {
                                setMutating(false);
                              }
                            }}
                          >
                            {strings.confirmRemove}
                          </button>
                        </div>
                      </div>
                    )}
                  </div>
                </>
              )}
            </div>

            <div className="modal-footer" style={{ flexWrap: "wrap" }}>
              <a className="btn" href={api.playlistUrl(inspectItem.id)}>
                <IconExternal size={14} />
                Open in VLC
              </a>
              <a className="btn" href={api.streamUrl(inspectItem.id)} download={inspectItem.fileName}>
                <IconDownload size={14} />
                Download
              </a>
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => {
                  const target = inspectItem;
                  setInspectItem(null);
                  onSelectMedia(target, visibleVideos);
                }}
              >
                <IconPlay size={14} />
                Play
              </button>
            </div>
          </div>
        </div>
        );
      })()}

      {/* Create Empty Virtual Folder Modal */}
      {WEB_LIBRARY_EDIT_ENABLED && showCreateFolder && (() => {
        const cleanLeaf = normalizeFolderPath(createFolderLeaf);
        const cleanParent = normalizeFolderPath(createFolderParent);
        const previewPath = !cleanLeaf
          ? ""
          : cleanParent
            ? normalizeFolderPath(`${cleanParent} / ${cleanLeaf}`)
            : cleanLeaf;

        return (
          <div className="modal-backdrop" onClick={() => setShowCreateFolder(false)}>
            <div className="modal-card" onClick={(e) => e.stopPropagation()}>
              <div className="modal-header">
                <h2 className="modal-title" style={{ fontSize: 16 }}>
                  Buat Folder Kosong
                </h2>
                <button className="btn-icon" onClick={() => setShowCreateFolder(false)} aria-label="Close">
                  <IconClose size={16} />
                </button>
              </div>

              {mutateError && <div className="error-box">{mutateError}</div>}

              <div style={{ display: "flex", flexDirection: "column", gap: 12 }}>
                <div className="field">
                  <label htmlFor="create-folder-name">Nama Folder Baru</label>
                  <input
                    id="create-folder-name"
                    type="text"
                    maxLength={100}
                    placeholder={cleanParent ? "Misal: Season 1" : "Misal: Documentary Series"}
                    value={createFolderLeaf}
                    onChange={(e) => setCreateFolderLeaf(e.target.value)}
                  />
                </div>

                <div className="field">
                  <label htmlFor="create-folder-parent">Folder Induk</label>
                  <div className="chip-wrap" style={{ marginBottom: 6 }}>
                    <button
                      type="button"
                      className={createFolderParent.trim() === "" ? "btn btn-primary" : "btn"}
                      style={{ height: 28, fontSize: 12, padding: "0 10px" }}
                      onClick={() => setCreateFolderParent("")}
                    >
                      Utama (Root)
                    </button>
                    {existingFolderNames.map((fname) => (
                      <button
                        key={fname}
                        type="button"
                        className={cleanParent === fname ? "btn btn-primary" : "btn"}
                        style={{ height: 28, fontSize: 12, padding: "0 10px" }}
                        onClick={() => setCreateFolderParent(fname)}
                      >
                        {fname}
                      </button>
                    ))}
                  </div>
                  <input
                    id="create-folder-parent"
                    type="text"
                    maxLength={100}
                    placeholder="Kosong = Utama (Root)"
                    value={createFolderParent}
                    onChange={(e) => setCreateFolderParent(e.target.value)}
                  />
                  {previewPath && (
                    <span className="badge-pill mono-time" style={{ alignSelf: "flex-start", marginTop: 4 }}>
                      Lokasi: {previewPath}
                    </span>
                  )}
                </div>
              </div>

              <div className="modal-footer">
                <button type="button" className="btn" onClick={() => setShowCreateFolder(false)}>
                  Cancel
                </button>
                <button
                  type="button"
                  className="btn btn-primary"
                  disabled={mutating || !previewPath}
                  onClick={async () => {
                    if (!previewPath) return;
                    setMutating(true);
                    setMutateError(null);
                    try {
                      await api.createFolder(previewPath);
                      setShowCreateFolder(false);
                      onSelectFolder(previewPath);
                      onLibraryMutated();
                    } catch {
                      setMutateError("Gagal membuat folder kosong di FILOME.");
                    } finally {
                      setMutating(false);
                    }
                  }}
                >
                  {mutating ? "Creating..." : "Buat & Buka"}
                </button>
              </div>
            </div>
          </div>
        );
      })()}

      {/* Manage Folder Modal (Virtual Rename + Interactive Directory Move + Remove from FILOME Access) */}
      {WEB_LIBRARY_EDIT_ENABLED && manageFolder && (() => {
        const currentParent = manageFolder.isMoviesBucket ? null : parentFolderPath(manageFolder.fullPath);
        const cleanLeaf = normalizeFolderPath(folderLeafName);
        const computedRenamePath = !cleanLeaf
          ? ""
          : currentParent
            ? normalizeFolderPath(`${currentParent} / ${cleanLeaf}`)
            : cleanLeaf;
        const canSaveRename =
          Boolean(computedRenamePath) &&
          (manageFolder.isMoviesBucket || computedRenamePath !== manageFolder.fullPath);

        return (
          <div className="modal-backdrop" onClick={() => setManageFolder(null)}>
            <div className="modal-card" onClick={(e) => e.stopPropagation()}>
              <div className="modal-header">
                <h2 className="modal-title" style={{ fontSize: 16 }}>
                  {strings.manageFolder}
                </h2>
                <button className="btn-icon" onClick={() => setManageFolder(null)} aria-label="Close">
                  <IconClose size={16} />
                </button>
              </div>

              {mutateError && <div className="error-box">{mutateError}</div>}

              <div style={{ display: "flex", flexDirection: "column", gap: 12 }}>
                <div className="field">
                  <label htmlFor="rename-folder-input">{strings.folderNameLabel}</label>
                  <div style={{ display: "flex", gap: 8 }}>
                    <input
                      id="rename-folder-input"
                      type="text"
                      maxLength={100}
                      placeholder={strings.language === "id" ? "Misal: Season 1" : "e.g., Season 1"}
                      value={folderLeafName}
                      onChange={(e) => setFolderLeafName(e.target.value)}
                      style={{ flex: 1 }}
                    />
                    <button
                      type="button"
                      className="btn btn-primary"
                      disabled={mutating || !canSaveRename}
                      onClick={async () => {
                        if (!computedRenamePath) return;
                        setMutating(true);
                        setMutateError(null);
                        try {
                          await api.renameFolder(
                            manageFolder.isMoviesBucket ? null : manageFolder.fullPath,
                            computedRenamePath,
                            manageFolder.isMoviesBucket,
                          );
                          if (selectedFolder === manageFolder.fullPath) {
                            onSelectFolder(computedRenamePath);
                          } else if (
                            !manageFolder.isMoviesBucket &&
                            selectedFolder?.startsWith(`${manageFolder.fullPath} / `)
                          ) {
                            onSelectFolder(
                              computedRenamePath + selectedFolder.slice(manageFolder.fullPath.length),
                            );
                          }
                          setManageFolder(null);
                          onLibraryMutated();
                        } catch {
                          setMutateError("Failed to save folder name.");
                        } finally {
                          setMutating(false);
                        }
                      }}
                    >
                      {mutating ? strings.saving : strings.saveFolderChanges}
                    </button>
                  </div>
                </div>

                <div className="field">
                  <label>{strings.folderLocationLabel}</label>
                  <div
                    style={{
                      display: "flex",
                      alignItems: "center",
                      justifyContent: "space-between",
                      gap: 10,
                      padding: "8px 10px",
                      borderRadius: "var(--radius-md)",
                      border: "1px solid var(--border-hairline)",
                      background: "var(--bg-surface-card)",
                    }}
                  >
                    <div style={{ display: "flex", alignItems: "center", gap: 8, minWidth: 0 }}>
                      <IconFolder size={16} style={{ flexShrink: 0, color: "var(--text-muted)" }} />
                      <span
                        style={{
                          fontSize: 13,
                          fontWeight: 500,
                          overflow: "hidden",
                          textOverflow: "ellipsis",
                          whiteSpace: "nowrap",
                        }}
                      >
                        {currentParent ?? `${strings.rootDirectory} (Root)`}
                      </span>
                    </div>
                    <button
                      type="button"
                      className="btn"
                      style={{ height: 30, fontSize: 12, padding: "0 10px", flexShrink: 0 }}
                      onClick={() => {
                        const target = manageFolder;
                        const leaf = cleanLeaf || target.displayName;
                        setManageFolder(null);
                        setDirectoryMoveRequest({
                          kind: "folder",
                          folder: target,
                          leafName: leaf,
                        });
                      }}
                    >
                      {strings.changeFolderLocation}
                    </button>
                  </div>
                  <span style={{ fontSize: 12, color: "var(--text-muted)" }}>
                    {strings.folderLocationHint}
                  </span>
                </div>

                <div style={{ borderTop: "1px solid var(--border-hairline)", paddingTop: 12 }}>
                  {!confirmDeleteFolder ? (
                    <button
                      type="button"
                      className="btn btn-danger"
                      onClick={() => setConfirmDeleteFolder(true)}
                    >
                      {strings.removeFolderFromFilome}
                    </button>
                  ) : (
                    <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                      <span style={{ fontSize: 12, color: "var(--color-error)" }}>
                        {strings.language === "id"
                          ? `Hapus folder "${manageFolder.displayName}" (${manageFolder.items.length} video) dari akses FILOME? File dan folder asli di penyimpanan HP tetap aman.`
                          : `Remove folder "${manageFolder.displayName}" (${manageFolder.items.length} videos) from FILOME access? Real files on your phone stay safe.`}
                      </span>
                      <div style={{ display: "flex", gap: 8 }}>
                        <button
                          type="button"
                          className="btn"
                          onClick={() => setConfirmDeleteFolder(false)}
                        >
                          {strings.cancel}
                        </button>
                        <button
                          type="button"
                          className="btn btn-danger"
                          disabled={mutating}
                          onClick={async () => {
                            setMutating(true);
                            setMutateError(null);
                            try {
                              await api.deleteFolder(
                                manageFolder.isMoviesBucket ? null : manageFolder.fullPath,
                                manageFolder.isMoviesBucket,
                              );
                              if (
                                selectedFolder === manageFolder.fullPath ||
                                (!manageFolder.isMoviesBucket &&
                                  selectedFolder?.startsWith(`${manageFolder.fullPath} / `))
                              ) {
                                onSelectFolder(parentFolderPath(manageFolder.fullPath));
                              }
                              setManageFolder(null);
                              onLibraryMutated();
                            } catch {
                              setMutateError("Failed to remove folder.");
                            } finally {
                              setMutating(false);
                            }
                          }}
                        >
                          {strings.confirmRemove}
                        </button>
                      </div>
                    </div>
                  )}
                </div>
              </div>
            </div>
          </div>
        );
      })()}

      {/* Interactive Navigable Directory Move Picker ("Pindahkan ke Sini" / "Move Here") */}
      {WEB_LIBRARY_EDIT_ENABLED && directoryMoveRequest && (() => {
        const isId = strings.language === "id";
        const modalTitle =
          directoryMoveRequest.kind === "batch"
            ? isId
              ? `Pindahkan ${directoryMoveRequest.ids.length} Video`
              : `Move ${directoryMoveRequest.ids.length} Videos`
            : directoryMoveRequest.kind === "single"
              ? isId
                ? "Pindahkan Video"
                : "Move Video"
              : isId
                ? `Pindahkan Folder "${directoryMoveRequest.leafName}"`
                : `Move Folder "${directoryMoveRequest.leafName}"`;

        const initialPath =
          directoryMoveRequest.kind === "batch"
            ? selectedFolder && selectedFolder !== MOVIES_BUCKET_KEY
              ? selectedFolder
              : null
            : directoryMoveRequest.kind === "single"
              ? normalizeFolderPath(directoryMoveRequest.item.seriesName) || null
              : directoryMoveRequest.folder.isMoviesBucket
                ? null
                : parentFolderPath(directoryMoveRequest.folder.fullPath);

        const excludedPath =
          directoryMoveRequest.kind === "folder" && !directoryMoveRequest.folder.isMoviesBucket
            ? directoryMoveRequest.folder.fullPath
            : null;

        const currentParentForFolder =
          directoryMoveRequest.kind === "folder" && !directoryMoveRequest.folder.isMoviesBucket
            ? parentFolderPath(directoryMoveRequest.folder.fullPath)
            : null;

        return (
          <DirectoryPickerModal
            title={modalTitle}
            mode={directoryMoveRequest.kind === "folder" ? "folder" : "videos"}
            catalog={catalog}
            strings={strings}
            initialPath={initialPath}
            excludedFolderPath={excludedPath}
            currentParentForFolder={currentParentForFolder}
            busy={mutating}
            onCreateFolder={async (newFullPath) => {
              await api.createFolder(newFullPath);
              onLibraryMutated();
            }}
            onConfirmMove={async (destinationPath) => {
              setMutating(true);
              try {
                if (directoryMoveRequest.kind === "batch") {
                  await Promise.all(
                    directoryMoveRequest.ids.map((id) =>
                      api
                        .updateMedia(id, {
                          seriesName: destinationPath || undefined,
                          clearSeries: !destinationPath,
                        })
                        .catch(() => null),
                    ),
                  );
                  exitMultiSelect();
                } else if (directoryMoveRequest.kind === "single") {
                  await api.updateMedia(directoryMoveRequest.item.id, {
                    title: directoryMoveRequest.editedTitle,
                    seriesName: destinationPath || undefined,
                    clearSeries: !destinationPath,
                    sortOrder: directoryMoveRequest.editedOrder,
                  });
                } else {
                  const oldFull = directoryMoveRequest.folder.fullPath;
                  const isMovies = directoryMoveRequest.folder.isMoviesBucket;
                  const targetPath = destinationPath
                    ? normalizeFolderPath(`${destinationPath} / ${directoryMoveRequest.leafName}`)
                    : directoryMoveRequest.leafName;
                  await api.renameFolder(isMovies ? null : oldFull, targetPath, isMovies);
                  if (selectedFolder === oldFull) {
                    onSelectFolder(targetPath);
                  } else if (!isMovies && selectedFolder?.startsWith(`${oldFull} / `)) {
                    onSelectFolder(targetPath + selectedFolder.slice(oldFull.length));
                  }
                }
                setDirectoryMoveRequest(null);
                onLibraryMutated();
              } finally {
                setMutating(false);
              }
            }}
            onClose={() => setDirectoryMoveRequest(null)}
          />
        );
      })()}

      {/* Bulk Remove Confirmation Modal */}
      {WEB_LIBRARY_EDIT_ENABLED && confirmBulkDelete && (
        <div className="modal-backdrop" onClick={() => setConfirmBulkDelete(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h2 className="modal-title" style={{ fontSize: 16 }}>
                Hapus {selectedIds.size} Video dari FILOME?
              </h2>
              <button
                className="btn-icon"
                onClick={() => setConfirmBulkDelete(false)}
                aria-label="Close"
              >
                <IconClose size={16} />
              </button>
            </div>
            <p className="section-meta" style={{ margin: 0 }}>
              Video yang dipilih hanya dihapus dari daftar &amp; akses FILOME. File asli di penyimpanan HP tetap aman.
            </p>
            <div className="modal-footer">
              <button
                type="button"
                className="btn"
                onClick={() => setConfirmBulkDelete(false)}
              >
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-danger"
                disabled={mutating}
                onClick={async () => {
                  setMutating(true);
                  try {
                    await Promise.all(
                      Array.from(selectedIds).map((id) => api.deleteMedia(id).catch(() => null)),
                    );
                    setConfirmBulkDelete(false);
                    exitMultiSelect();
                    onLibraryMutated();
                  } finally {
                    setMutating(false);
                  }
                }}
              >
                {mutating ? "Removing..." : "Konfirmasi Hapus"}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
