import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api, ApiError, detectDefaultDeviceName } from "./api";
import { DevicesModal } from "./components/DevicesModal";
import { FilomeBrand } from "./components/FilomeBrand";
import {
  IconBack,
  IconDevices,
  IconFilm,
  IconFolder,
  IconGrid,
  IconHistory,
  IconList,
  IconMoon,
  IconMore,
  IconPlay,
  IconRefresh,
  IconSearch,
  IconSettings,
  IconSidebar,
  IconSliders,
  IconSun,
} from "./components/Icons";
import {
  DEFAULT_BROWSER_PREFS,
  LibraryView,
  type BrowserPrefs,
} from "./components/LibraryView";
import { PairingView } from "./components/PairingView";
import { PlayerView } from "./components/PlayerView";
import { SettingsModal } from "./components/SettingsModal";
import { formatTime } from "./format";
import { getStrings } from "./i18n";
import { loadWebSettings, saveWebSettings, type WebAppSettings } from "./settings";
import type { DeviceInfo, MediaCatalog, MediaItem, ServerInfo, WatchProgress } from "./types";

const EMPTY_CATALOG: MediaCatalog = { items: [], total: 0, series: [], movies: [], folders: [] };

const MOVIES_BUCKET_KEY = "__filome_movies__";

function normalizeFolderPath(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const parts = raw
    .split(/[\\/]/)
    .map((segment) => segment.trim())
    .filter(Boolean);
  return parts.length > 0 ? parts.join(" / ") : null;
}

function parentFolderPath(path: string | null): string | null {
  if (!path || path === MOVIES_BUCKET_KEY) return null;
  const idx = path.lastIndexOf(" / ");
  return idx > 0 ? path.slice(0, idx) : null;
}

type ThemeMode = "light" | "dark";
type NavSection = "videos" | "history";

function loadSavedTheme(): ThemeMode {
  try {
    const raw = window.localStorage.getItem("filome-theme");
    if (raw === "dark" || raw === "light") return raw;
  } catch {
    // ignore storage errors
  }
  return "light";
}

function loadSavedPrefs(): BrowserPrefs {
  try {
    const raw = window.localStorage.getItem("filome-browser-prefs");
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<BrowserPrefs>;
      return {
        ...DEFAULT_BROWSER_PREFS,
        ...parsed,
        fields: { ...DEFAULT_BROWSER_PREFS.fields, ...(parsed.fields ?? {}) },
      };
    }
  } catch {
    // ignore malformed prefs
  }
  return DEFAULT_BROWSER_PREFS;
}

export function App() {
  const [theme, setTheme] = useState<ThemeMode>(loadSavedTheme);
  const [settings, setSettings] = useState<WebAppSettings>(loadWebSettings);
  const strings = useMemo(() => getStrings(settings.language), [settings.language]);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [navSection, setNavSection] = useState<NavSection>("videos");
  const [selectedFolder, setSelectedFolder] = useState<string | null>(null);
  const [prefs, setPrefs] = useState<BrowserPrefs>(loadSavedPrefs);
  const [showOptionsModal, setShowOptionsModal] = useState(false);
  const [showSettingsModal, setShowSettingsModal] = useState(false);
  const [showRecentPopover, setShowRecentPopover] = useState(false);
  const [showOverflowMenu, setShowOverflowMenu] = useState(false);
  const [showResetConfirm, setShowResetConfirm] = useState(false);
  const [resettingHistory, setResettingHistory] = useState(false);

  const [booting, setBooting] = useState(true);
  const [serverInfo, setServerInfo] = useState<ServerInfo | null>(null);
  const [deviceInfo, setDeviceInfo] = useState<DeviceInfo | null>(null);
  const [pairError, setPairError] = useState<string | null>(null);

  const [catalog, setCatalog] = useState<MediaCatalog>(EMPTY_CATALOG);
  const [progressMap, setProgressMap] = useState<Record<string, WatchProgress>>({});
  const [searchQuery, setSearchQuery] = useState("");
  const [activeMedia, setActiveMedia] = useState<MediaItem | null>(null);
  const [activeQueue, setActiveQueue] = useState<MediaItem[] | null>(null);
  const [showDevices, setShowDevices] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const popoverRef = useRef<HTMLDivElement | null>(null);
  const overflowRef = useRef<HTMLDivElement | null>(null);

  // Sync light/dark theme attribute on <html>
  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute("content", theme === "dark" ? "#101010" : "#ffffff");
    try {
      window.localStorage.setItem("filome-theme", theme);
    } catch {
      // ignore
    }
  }, [theme]);

  // Close popovers on outside click
  useEffect(() => {
    if (!showRecentPopover && !showOverflowMenu) return;
    const handler = (e: MouseEvent) => {
      if (popoverRef.current && !popoverRef.current.contains(e.target as Node)) {
        setShowRecentPopover(false);
      }
      if (overflowRef.current && !overflowRef.current.contains(e.target as Node)) {
        setShowOverflowMenu(false);
      }
    };
    window.addEventListener("mousedown", handler);
    return () => window.removeEventListener("mousedown", handler);
  }, [showRecentPopover, showOverflowMenu]);

  const handleChangePrefs = useCallback((next: BrowserPrefs) => {
    setPrefs(next);
    try {
      window.localStorage.setItem("filome-browser-prefs", JSON.stringify(next));
    } catch {
      // ignore
    }
  }, []);

  const handleChangeSettings = useCallback((next: WebAppSettings) => {
    setSettings(next);
    saveWebSettings(next);
  }, []);

  const loadLibrary = useCallback(async () => {
    setRefreshing(true);
    try {
      const [cat, prog] = await Promise.all([api.getMediaCatalog(), api.listProgress()]);
      setCatalog(cat);
      const map: Record<string, WatchProgress> = {};
      for (const item of prog.items) {
        map[item.mediaId] = item;
      }
      setProgressMap(map);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        setDeviceInfo((prev) => (prev ? { ...prev, authenticated: false } : null));
        setActiveMedia(null);
      }
    } finally {
      setRefreshing(false);
    }
  }, []);

  const bootstrap = useCallback(async () => {
    setBooting(true);
    setPairError(null);
    try {
      const params = new URLSearchParams(window.location.search);
      const pairToken = params.get("pair");
      if (pairToken) {
        window.history.replaceState({}, "", "/");
        try {
          await api.pairDevice(pairToken, detectDefaultDeviceName(), "web");
        } catch (err) {
          setPairError(
            err instanceof ApiError
              ? err.message
              : "QR pairing token expired or already used. Tap New PIN on your phone.",
          );
        }
      }

      const [srv, dev] = await Promise.all([api.getServerInfo(), api.getDeviceInfo()]);
      setServerInfo(srv);
      setDeviceInfo(dev);

      if (dev.authenticated || !dev.authRequired) {
        await loadLibrary();
      }
    } catch {
      setPairError("Cannot reach FILOME server on your local Wi-Fi network.");
    } finally {
      setBooting(false);
    }
  }, [loadLibrary]);

  useEffect(() => {
    void bootstrap();
  }, [bootstrap]);

  // Auto-sync latest phone watch progress whenever returning to this browser tab
  useEffect(() => {
    const handleFocus = () => {
      if (!activeMedia && (deviceInfo?.authenticated || !deviceInfo?.authRequired)) {
        void loadLibrary();
      }
    };
    window.addEventListener("focus", handleFocus);
    return () => window.removeEventListener("focus", handleFocus);
  }, [activeMedia, deviceInfo, loadLibrary]);

  const handleProgressSaved = useCallback((progress: WatchProgress) => {
    setProgressMap((prev) => ({ ...prev, [progress.mediaId]: progress }));
  }, []);

  // Close recent popover whenever user switches folder or section
  useEffect(() => {
    setShowRecentPopover(false);
  }, [selectedFolder, navSection]);

  const recentItems = useMemo(() => {
    const scopedItems =
      navSection === "history" || selectedFolder === null
        ? catalog.items
        : selectedFolder === MOVIES_BUCKET_KEY
          ? catalog.movies
          : catalog.items.filter((item) => {
              const norm = normalizeFolderPath(item.seriesName);
              return (
                norm === selectedFolder ||
                (norm !== null && norm.startsWith(`${selectedFolder} / `))
              );
            });
    const byId = new Map(scopedItems.map((item) => [item.id, item]));
    return Object.values(progressMap)
      .filter((p) => p.positionMs > 0 && byId.has(p.mediaId))
      .sort((a, b) => b.updatedAt - a.updatedAt)
      .slice(0, 5)
      .map((p) => ({ item: byId.get(p.mediaId)!, progress: p }));
  }, [catalog.items, catalog.movies, navSection, progressMap, selectedFolder]);

  const rootFolderCount = useMemo(() => {
    const roots = new Set<string>();
    for (const s of catalog.series) {
      const seg0 = s.name.split(" / ")[0]?.trim();
      if (seg0) roots.add(seg0);
    }
    for (const f of catalog.folders ?? []) {
      const seg0 = f.split(" / ")[0]?.trim();
      if (seg0) roots.add(seg0);
    }
    return roots.size + (catalog.movies.length > 0 ? 1 : 0);
  }, [catalog.series, catalog.folders, catalog.movies.length]);

  const latestResume = useMemo(
    () => recentItems.find((entry) => !entry.progress.completed) ?? recentItems[0] ?? null,
    [recentItems],
  );

  const siblingEpisodes = useMemo(() => {
    if (activeQueue && activeQueue.length > 0) return activeQueue;
    if (!activeMedia?.seriesName) return [];
    const group = catalog.series.find((s) => s.name === activeMedia.seriesName);
    return group?.episodes ?? [];
  }, [activeQueue, activeMedia, catalog.series]);

  const openMedia = useCallback((item: MediaItem, queue?: MediaItem[]) => {
    setActiveQueue(queue ?? null);
    setActiveMedia(item);
    setShowRecentPopover(false);
  }, []);

  if (booting) {
    return (
      <div className="pair-center">
        <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
          <FilomeBrand variant="symbol" theme={theme} height={32} />
          <span className="section-meta">Connecting to FILOME...</span>
        </div>
      </div>
    );
  }

  const needsPairing = deviceInfo ? deviceInfo.authRequired && !deviceInfo.authenticated : true;
  if (needsPairing) {
    return (
      <PairingView
        serverInfo={serverInfo}
        theme={theme}
        initialError={pairError}
        onPaired={() => void bootstrap()}
      />
    );
  }

  if (activeMedia) {
    return (
      <PlayerView
        media={activeMedia}
        siblingEpisodes={siblingEpisodes}
        settings={settings}
        onBack={() => {
          setActiveMedia(null);
          setActiveQueue(null);
          void loadLibrary();
        }}
        onSelectMedia={(item) => setActiveMedia(item)}
        onProgressSaved={handleProgressSaved}
      />
    );
  }

  return (
    <div className="app-layout">
      {/* Left Collapsible Sidebar (DESIGN.md Screen 1 Web) */}
      <aside className={sidebarCollapsed ? "sidebar collapsed" : "sidebar"}>
        <div className="sidebar-head">
          <button
            className="brand-btn"
            onClick={() => {
              setNavSection("videos");
              setSelectedFolder(null);
            }}
            title="FILOME"
            aria-label="FILOME Home"
          >
            <FilomeBrand
              variant={sidebarCollapsed ? "symbol" : "horizontal"}
              theme={theme}
              height={sidebarCollapsed ? 30 : 34}
            />
          </button>
          {!sidebarCollapsed && (
            <button
              className="btn-icon btn-icon-ghost"
              onClick={() => setSidebarCollapsed(true)}
              aria-label="Collapse sidebar"
              title="Collapse sidebar"
            >
              <IconSidebar size={16} />
            </button>
          )}
        </div>

        {sidebarCollapsed && (
          <button
            className="btn-icon btn-icon-ghost"
            onClick={() => setSidebarCollapsed(false)}
            aria-label="Expand sidebar"
            title="Expand sidebar"
          >
            <IconSidebar size={16} />
          </button>
        )}

        {!sidebarCollapsed && serverInfo && (
          <div className="host-status" title={serverInfo.deviceName}>
            <span className="host-dot" />
            <span className="host-name">{serverInfo.deviceName}</span>
          </div>
        )}

        <nav className="sidebar-nav" aria-label="Primary navigation">
          <button
            className={
              navSection === "videos" && prefs.hierarchy === "folders"
                ? "sidebar-item active"
                : "sidebar-item"
            }
            onClick={() => {
              setNavSection("videos");
              setSelectedFolder(null);
              handleChangePrefs({ ...prefs, hierarchy: "folders" });
            }}
            title="Folders"
          >
            <IconFolder size={17} />
            {!sidebarCollapsed && (
              <>
                <span>{strings.folders}</span>
                <span className="sidebar-count">{rootFolderCount}</span>
              </>
            )}
          </button>

          <button
            className={
              navSection === "videos" && prefs.hierarchy === "all"
                ? "sidebar-item active"
                : "sidebar-item"
            }
            onClick={() => {
              setNavSection("videos");
              setSelectedFolder(null);
              handleChangePrefs({ ...prefs, hierarchy: "all" });
            }}
            title={strings.allVideos}
          >
            <IconFilm size={17} />
            {!sidebarCollapsed && (
              <>
                <span>{strings.videos}</span>
                <span className="sidebar-count">{catalog.total}</span>
              </>
            )}
          </button>

          <button
            className={navSection === "history" ? "sidebar-item active" : "sidebar-item"}
            onClick={() => {
              setNavSection("history");
              setSelectedFolder(null);
            }}
            title={strings.history}
          >
            <IconHistory size={17} />
            {!sidebarCollapsed && (
              <>
                <span>{strings.history}</span>
                <span className="sidebar-count">{recentItems.length}</span>
              </>
            )}
          </button>

          <button
            className="sidebar-item"
            onClick={() => setShowDevices(true)}
            title={strings.pairedDevices}
          >
            <IconDevices size={17} />
            {!sidebarCollapsed && <span>{strings.devices}</span>}
          </button>

          <button
            className="sidebar-item"
            onClick={() => void loadLibrary()}
            disabled={refreshing}
            title={strings.syncLibrary}
          >
            <IconRefresh size={17} />
            {!sidebarCollapsed && <span>{refreshing ? strings.syncing : strings.syncLibrary}</span>}
          </button>

          <button
            className="sidebar-item"
            onClick={() => setShowSettingsModal(true)}
            title={strings.settings}
          >
            <IconSettings size={17} />
            {!sidebarCollapsed && <span>{strings.settings}</span>}
          </button>
        </nav>

        <div className="sidebar-footer">
          {sidebarCollapsed ? (
            <button
              className="btn-icon"
              onClick={() => setTheme((t) => (t === "light" ? "dark" : "light"))}
              aria-label="Toggle theme"
              title="Toggle Light/Dark theme"
            >
              {theme === "light" ? <IconMoon size={16} /> : <IconSun size={16} />}
            </button>
          ) : (
            <div className="nav-pill-group" style={{ width: "100%" }}>
              <button
                type="button"
                className={theme === "light" ? "nav-pill-btn active" : "nav-pill-btn"}
                style={{ flex: 1 }}
                onClick={() => setTheme("light")}
              >
                <IconSun size={14} />
                {strings.light}
              </button>
              <button
                type="button"
                className={theme === "dark" ? "nav-pill-btn active" : "nav-pill-btn"}
                style={{ flex: 1 }}
                onClick={() => setTheme("dark")}
              >
                <IconMoon size={14} />
                {strings.dark}
              </button>
            </div>
          )}
        </div>
      </aside>

      {/* Main Content Area */}
      <div className="main-column">
        {/* Top Utility Bar (64px) */}
        <header className="topbar">
          <div className="breadcrumb">
            {selectedFolder ? (
              <>
                <button
                  className="btn-icon"
                  onClick={() => setSelectedFolder(parentFolderPath(selectedFolder))}
                  aria-label="Go up one folder"
                >
                  <IconBack size={16} />
                </button>
                <button className="breadcrumb-crumb" onClick={() => setSelectedFolder(null)}>
                  {strings.folders}
                </button>
                {selectedFolder === MOVIES_BUCKET_KEY ? (
                  <>
                    <span className="section-meta">/</span>
                    <h1 className="breadcrumb-title">Movies &amp; Videos</h1>
                  </>
                ) : (
                  selectedFolder.split(" / ").map((segment, idx, arr) => {
                    const crumbPath = arr.slice(0, idx + 1).join(" / ");
                    const isLast = idx === arr.length - 1;
                    return (
                      <span
                        key={crumbPath}
                        style={{ display: "inline-flex", alignItems: "center", gap: 8, minWidth: 0 }}
                      >
                        <span className="section-meta">/</span>
                        {isLast ? (
                          <h1 className="breadcrumb-title">{segment}</h1>
                        ) : (
                          <button
                            className="breadcrumb-crumb"
                            onClick={() => setSelectedFolder(crumbPath)}
                          >
                            {segment}
                          </button>
                        )}
                      </span>
                    );
                  })
                )}
              </>
            ) : (
              <h1 className="breadcrumb-title">
                {navSection === "history"
                  ? strings.watchHistory
                  : prefs.hierarchy === "folders"
                    ? strings.folders
                    : strings.allVideos}
              </h1>
            )}
          </div>

          <div className="search-wrap">
            <span className="search-icon">
              <IconSearch size={15} />
            </span>
            <input
              type="search"
              className="search-input"
              placeholder={strings.searchPlaceholder}
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
            />
          </div>

          <div className="nav-pill-group" role="group" aria-label="View mode">
            <button
              type="button"
              className={prefs.viewMode === "list" ? "nav-pill-btn active" : "nav-pill-btn"}
              onClick={() => handleChangePrefs({ ...prefs, viewMode: "list" })}
              aria-label="List view"
              title="List view"
            >
              <IconList size={15} />
            </button>
            <button
              type="button"
              className={prefs.viewMode === "grid" ? "nav-pill-btn active" : "nav-pill-btn"}
              onClick={() => handleChangePrefs({ ...prefs, viewMode: "grid" })}
              aria-label="Grid view"
              title="Grid view"
            >
              <IconGrid size={15} />
            </button>
          </div>

          <button
            className="btn-icon"
            onClick={() => setShowOptionsModal(true)}
            aria-label="View and sort options"
            title="View & Sort Options"
          >
            <IconSliders size={16} />
          </button>

          {/* Top-right Overflow Menu (⋮) */}
          <div className="resume-split" ref={overflowRef}>
            <button
              className="btn-icon"
              onClick={() => setShowOverflowMenu((v) => !v)}
              aria-label="More options"
              title="More options"
            >
              <IconMore size={16} />
            </button>
            {showOverflowMenu && (
              <div className="resume-popover" style={{ width: 220 }}>
                <button
                  className="resume-popover-item"
                  onClick={() => {
                    setShowOverflowMenu(false);
                    setShowOptionsModal(true);
                  }}
                >
                  <span>{strings.viewSortOptions}</span>
                </button>
                <button
                  className="resume-popover-item"
                  onClick={() => {
                    setShowOverflowMenu(false);
                    void loadLibrary();
                  }}
                >
                  <span>{strings.syncLibrary}</span>
                </button>
                <button
                  className="resume-popover-item"
                  onClick={() => {
                    setShowOverflowMenu(false);
                    setShowDevices(true);
                  }}
                >
                  <span>{strings.pairedDevices}</span>
                </button>
                <button
                  className="resume-popover-item"
                  onClick={() => {
                    setShowOverflowMenu(false);
                    setShowSettingsModal(true);
                  }}
                >
                  <IconSettings size={14} />
                  <span>{strings.settings}</span>
                </button>
                <div style={{ height: 1, background: "var(--border-hairline)", margin: "4px 0" }} />
                <button
                  className="resume-popover-item"
                  style={{ color: "var(--color-error)" }}
                  onClick={() => {
                    setShowOverflowMenu(false);
                    setShowResetConfirm(true);
                  }}
                >
                  <span>{strings.resetWatchHistory}</span>
                </button>
              </div>
            )}
          </div>

          {latestResume && (
            <div className="resume-split" ref={popoverRef}>
              <button
                className="btn btn-primary"
                style={{ borderTopRightRadius: recentItems.length > 1 ? 0 : undefined, borderBottomRightRadius: recentItems.length > 1 ? 0 : undefined }}
                onClick={() => openMedia(latestResume.item)}
                title={`Resume ${latestResume.item.title}`}
              >
                <IconPlay size={14} />
                <span>{strings.resumeLast}</span>
              </button>
              {recentItems.length > 1 && (
                <button
                  className="btn btn-primary"
                  style={{
                    padding: "0 8px",
                    borderTopLeftRadius: 0,
                    borderBottomLeftRadius: 0,
                    borderLeft: "1px solid rgba(128,128,128,0.35)",
                  }}
                  onClick={() => setShowRecentPopover((v) => !v)}
                  aria-label="Recent watch history"
                >
                  ▾
                </button>
              )}

              {showRecentPopover && (
                <div className="resume-popover">
                  <div className="resume-popover-head">
                    <span style={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>
                      {navSection === "history" || selectedFolder === null
                        ? "Recent History"
                        : selectedFolder === MOVIES_BUCKET_KEY
                          ? "Recent · Movies"
                          : `Recent · ${selectedFolder.split(" / ").pop() ?? selectedFolder}`}
                    </span>
                    <button
                      className="breadcrumb-crumb"
                      style={{ fontSize: 12 }}
                      onClick={() => {
                        setShowRecentPopover(false);
                        setNavSection("history");
                        setSelectedFolder(null);
                      }}
                    >
                      View all
                    </button>
                  </div>
                  {recentItems.map(({ item, progress }) => (
                    <button
                      key={item.id}
                      className="resume-popover-item"
                      onClick={() => openMedia(item)}
                    >
                      <IconPlay size={14} />
                      <div style={{ minWidth: 0, flex: 1 }}>
                        <div className="item-title" style={{ fontSize: 13 }}>
                          {item.title}
                        </div>
                        <div className="item-sub mono-time" style={{ fontSize: 11 }}>
                          {progress.completed ? "Watched" : formatTime(progress.positionMs)}
                          {item.seriesName ? ` · ${item.seriesName}` : ""}
                        </div>
                      </div>
                    </button>
                  ))}
                </div>
              )}
            </div>
          )}
        </header>

        <main className="main-content">
          <LibraryView
            catalog={catalog}
            progressMap={progressMap}
            searchQuery={searchQuery}
            section={navSection}
            prefs={prefs}
            strings={strings}
            selectedFolder={selectedFolder}
            onSelectFolder={setSelectedFolder}
            onChangePrefs={handleChangePrefs}
            onSelectMedia={openMedia}
            onLibraryMutated={() => void loadLibrary()}
            showOptionsModal={showOptionsModal}
            onCloseOptionsModal={() => setShowOptionsModal(false)}
          />
        </main>
      </div>

      {showSettingsModal && (
        <SettingsModal
          settings={settings}
          strings={strings}
          theme={theme}
          onChangeTheme={setTheme}
          onChangeSettings={handleChangeSettings}
          onResetHistory={async () => {
            await api.resetAllHistory();
            setProgressMap({});
            await loadLibrary();
          }}
          onClose={() => setShowSettingsModal(false)}
        />
      )}

      {showResetConfirm && (
        <div className="modal-backdrop" onClick={() => setShowResetConfirm(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h2 className="modal-title" style={{ fontSize: 17 }}>
                {strings.resetHistoryTitle}
              </h2>
            </div>
            <p className="section-meta" style={{ margin: 0 }}>
              {strings.resetHistoryBody}
            </p>
            <div className="modal-footer">
              <button className="btn" onClick={() => setShowResetConfirm(false)}>
                {strings.cancel}
              </button>
              <button
                className="btn btn-danger"
                disabled={resettingHistory}
                onClick={async () => {
                  setResettingHistory(true);
                  try {
                    await api.resetAllHistory();
                    setProgressMap({});
                    setShowResetConfirm(false);
                    void loadLibrary();
                  } finally {
                    setResettingHistory(false);
                  }
                }}
              >
                {resettingHistory ? "..." : strings.resetAllHistory}
              </button>
            </div>
          </div>
        </div>
      )}

      {showDevices && (
        <DevicesModal
          currentDeviceId={deviceInfo?.deviceId ?? null}
          onClose={() => setShowDevices(false)}
          onRevokedSelf={() => {
            setShowDevices(false);
            setActiveMedia(null);
            setDeviceInfo((prev) => (prev ? { ...prev, authenticated: false } : null));
          }}
        />
      )}
    </div>
  );
}
