import { useMemo, useState } from "react";
import type { WebStrings } from "../i18n";
import type { MediaCatalog } from "../types";
import { IconBack, IconChevronRight, IconClose, IconFolder } from "./Icons";

interface DirectoryPickerModalProps {
  title: string;
  mode: "videos" | "folder";
  catalog: MediaCatalog;
  strings: WebStrings;
  initialPath: string | null;
  excludedFolderPath?: string | null;
  currentParentForFolder?: string | null;
  busy?: boolean;
  onCreateFolder: (fullPath: string) => Promise<void>;
  onConfirmMove: (destinationPath: string | null) => Promise<void>;
  onClose: () => void;
}

function normalizeFolderPath(raw: string | null | undefined): string {
  if (!raw) return "";
  return raw
    .split(/[/\\]/)
    .map((s) => s.trim())
    .filter((s) => s.length > 0 && !s.startsWith("."))
    .join(" / ")
    .slice(0, 120);
}

function parentOf(path: string | null): string | null {
  if (!path) return null;
  const idx = path.lastIndexOf(" / ");
  return idx > 0 ? path.slice(0, idx) : null;
}

function leafOf(path: string): string {
  const idx = path.lastIndexOf(" / ");
  return idx >= 0 ? path.slice(idx + 3) : path;
}

interface DirChild {
  fullPath: string;
  displayName: string;
  videoCount: number;
  subfolderCount: number;
}

export function DirectoryPickerModal({
  title,
  mode,
  catalog,
  strings,
  initialPath,
  excludedFolderPath,
  currentParentForFolder,
  busy = false,
  onCreateFolder,
  onConfirmMove,
  onClose,
}: DirectoryPickerModalProps) {
  const isId = strings.language === "id";
  const [browsePath, setBrowsePath] = useState<string | null>(initialPath);
  const [showNewFolder, setShowNewFolder] = useState(false);
  const [newFolderName, setNewFolderName] = useState("");
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const dirChildren = useMemo<DirChild[]>(() => {
    const videoCounts = new Map<string, number>();
    const subMap = new Map<string, Set<string>>();
    const prefix = browsePath ? `${browsePath} / ` : null;

    const register = (rawPath: string | null | undefined, hasVideo: boolean) => {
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
      const childFull = browsePath ? `${browsePath} / ${childSeg}` : childSeg;
      if (
        excludedFolderPath &&
        (childFull === excludedFolderPath || childFull.startsWith(`${excludedFolderPath} / `))
      ) {
        return;
      }
      videoCounts.set(childFull, (videoCounts.get(childFull) ?? 0) + (hasVideo ? 1 : 0));
      if (sepIdx >= 0) {
        const deeper = remainder.slice(sepIdx + 3);
        const subSeg = deeper.split(" / ")[0];
        const set = subMap.get(childFull) ?? new Set<string>();
        set.add(subSeg);
        subMap.set(childFull, set);
      }
    };

    for (const item of catalog.items) register(item.seriesName, true);
    for (const vf of catalog.folders ?? []) register(vf, false);

    return Array.from(videoCounts.entries())
      .sort(([a], [b]) =>
        leafOf(a).localeCompare(leafOf(b), undefined, { numeric: true, sensitivity: "base" }),
      )
      .map(([fullPath, videoCount]) => ({
        fullPath,
        displayName: leafOf(fullPath),
        videoCount,
        subfolderCount: subMap.get(fullPath)?.size ?? 0,
      }));
  }, [catalog.items, catalog.folders, browsePath, excludedFolderPath]);

  const breadcrumbs = useMemo(() => {
    if (!browsePath) return [];
    const parts = browsePath.split(" / ").filter(Boolean);
    return parts.map((label, idx) => ({
      label,
      fullPrefix: parts.slice(0, idx + 1).join(" / "),
    }));
  }, [browsePath]);

  const isSameFolderParent =
    mode === "folder" &&
    excludedFolderPath !== null &&
    excludedFolderPath !== undefined &&
    (browsePath ?? null) === (currentParentForFolder ?? null);

  const primaryLabel = browsePath
    ? strings.moveHere
    : mode === "folder"
      ? strings.moveToRoot
      : strings.moveToMovies;

  const destinationDisplay = browsePath
    ? browsePath
    : mode === "folder"
      ? `${strings.rootDirectory} (Root)`
      : strings.moviesBucket;

  const cleanNewLeaf = normalizeFolderPath(newFolderName);
  const newFullPath = !cleanNewLeaf
    ? ""
    : browsePath
      ? normalizeFolderPath(`${browsePath} / ${cleanNewLeaf}`)
      : cleanNewLeaf;

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal-card"
        style={{ maxWidth: 500, display: "flex", flexDirection: "column", gap: 12 }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="modal-header" style={{ marginBottom: 0 }}>
          <div>
            <h2 className="modal-title" style={{ fontSize: 17 }}>
              {title}
            </h2>
            <p className="section-meta" style={{ margin: "2px 0 0", fontSize: 12 }}>
              {isId
                ? `Masuk ke folder tujuan lalu klik "${strings.moveHere}". File asli di HP tidak dipindahkan.`
                : `Browse into your target folder then click "${strings.moveHere}". Real files on phone stay untouched.`}
            </p>
          </div>
          <div style={{ display: "flex", alignItems: "center", gap: 6, flexShrink: 0 }}>
            <button
              type="button"
              className="btn"
              style={{ height: 32, fontSize: 12, padding: "0 10px" }}
              onClick={() => setShowNewFolder((v) => !v)}
            >
              {strings.newFolderShort}
            </button>
            <button className="btn-icon" onClick={onClose} aria-label="Close">
              <IconClose size={16} />
            </button>
          </div>
        </div>

        {error && <div className="error-box">{error}</div>}

        {/* Up + Clickable Breadcrumb Bar */}
        <div
          style={{
            display: "flex",
            alignItems: "center",
            gap: 6,
            padding: "6px 8px",
            borderRadius: "var(--radius-md)",
            background: "var(--bg-surface-card)",
            border: "1px solid var(--border-hairline)",
            overflowX: "auto",
          }}
        >
          <button
            type="button"
            className="btn-icon"
            style={{ width: 28, height: 28, opacity: browsePath ? 1 : 0.35 }}
            disabled={!browsePath}
            onClick={() => setBrowsePath(parentOf(browsePath))}
            aria-label="Up"
          >
            <IconBack size={14} />
          </button>
          <button
            type="button"
            className="breadcrumb-crumb"
            style={{
              fontSize: 13,
              fontWeight: browsePath ? 500 : 600,
              color: browsePath ? "var(--text-muted)" : "var(--text-ink)",
            }}
            onClick={() => setBrowsePath(null)}
          >
            {strings.rootDirectory}
          </button>
          {breadcrumbs.map((crumb, idx) => {
            const isLast = idx === breadcrumbs.length - 1;
            return (
              <span
                key={crumb.fullPrefix}
                style={{ display: "inline-flex", alignItems: "center", gap: 4, flexShrink: 0 }}
              >
                <IconChevronRight size={13} style={{ color: "var(--text-muted-soft)" }} />
                <button
                  type="button"
                  className="breadcrumb-crumb"
                  style={{
                    fontSize: 13,
                    fontWeight: isLast ? 600 : 500,
                    color: isLast ? "var(--text-ink)" : "var(--text-muted)",
                  }}
                  onClick={() => setBrowsePath(crumb.fullPrefix)}
                >
                  {crumb.label}
                </button>
              </span>
            );
          })}
        </div>

        {/* Inline New Folder Creator inside current browsePath */}
        {showNewFolder && (
          <div
            style={{
              border: "1px solid var(--border-hairline)",
              borderRadius: "var(--radius-md)",
              background: "var(--bg-surface-card)",
              padding: 12,
              display: "flex",
              flexDirection: "column",
              gap: 8,
            }}
          >
            <span style={{ fontSize: 11, fontWeight: 600, color: "var(--text-muted)", letterSpacing: "0.06em" }}>
              {isId ? "BUAT FOLDER BARU DI SINI" : "NEW FOLDER HERE"}
            </span>
            <div style={{ display: "flex", gap: 8 }}>
              <input
                type="text"
                maxLength={100}
                placeholder={isId ? "Misal: Season 1" : "e.g., Season 1"}
                value={newFolderName}
                onChange={(e) => setNewFolderName(e.target.value)}
                style={{
                  flex: 1,
                  height: 36,
                  padding: "0 10px",
                  borderRadius: "var(--radius-md)",
                  border: "1px solid var(--border-hairline)",
                  background: "var(--bg-canvas)",
                }}
              />
              <button
                type="button"
                className="btn btn-primary"
                disabled={creating || !newFullPath}
                onClick={async () => {
                  if (!newFullPath) return;
                  setCreating(true);
                  setError(null);
                  try {
                    await onCreateFolder(newFullPath);
                    setBrowsePath(newFullPath);
                    setNewFolderName("");
                    setShowNewFolder(false);
                  } catch {
                    setError(isId ? "Gagal membuat folder." : "Failed to create folder.");
                  } finally {
                    setCreating(false);
                  }
                }}
              >
                {creating ? "..." : isId ? "Buat & Masuk" : "Create & Open"}
              </button>
            </div>
          </div>
        )}

        {/* Navigable Directory List */}
        <div
          style={{
            border: "1px solid var(--border-hairline)",
            borderRadius: "var(--radius-lg)",
            background: "var(--bg-canvas)",
            minHeight: 160,
            maxHeight: 280,
            overflowY: "auto",
          }}
        >
          {dirChildren.length === 0 ? (
            <div
              style={{
                padding: "32px 20px",
                textAlign: "center",
                display: "flex",
                flexDirection: "column",
                alignItems: "center",
                gap: 8,
                color: "var(--text-muted)",
              }}
            >
              <IconFolder size={22} />
              <span style={{ fontSize: 13 }}>{strings.noSubfoldersHere}</span>
            </div>
          ) : (
            dirChildren.map((dir, i) => (
              <button
                key={dir.fullPath}
                type="button"
                onClick={() => setBrowsePath(dir.fullPath)}
                style={{
                  width: "100%",
                  display: "flex",
                  alignItems: "center",
                  gap: 12,
                  padding: "10px 12px",
                  border: "none",
                  borderBottom:
                    i < dirChildren.length - 1 ? "1px solid var(--border-hairline-soft)" : "none",
                  background: "transparent",
                  cursor: "pointer",
                  textAlign: "left",
                }}
              >
                <div
                  style={{
                    width: 36,
                    height: 36,
                    borderRadius: "var(--radius-md)",
                    background: "var(--bg-surface-card)",
                    border: "1px solid var(--border-hairline)",
                    display: "inline-flex",
                    alignItems: "center",
                    justifyContent: "center",
                    flexShrink: 0,
                  }}
                >
                  <IconFolder size={17} />
                </div>
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div
                    style={{
                      fontWeight: 600,
                      fontSize: 14,
                      color: "var(--text-ink)",
                      overflow: "hidden",
                      textOverflow: "ellipsis",
                      whiteSpace: "nowrap",
                    }}
                  >
                    {dir.displayName}
                  </div>
                  <div style={{ fontSize: 12, color: "var(--text-muted)" }}>
                    {dir.subfolderCount > 0
                      ? `${dir.subfolderCount} ${isId ? "subfolder" : "subfolders"} · `
                      : ""}
                    {dir.videoCount} {isId ? "video" : "videos"}
                  </div>
                </div>
                <IconChevronRight size={16} style={{ color: "var(--text-muted)", flexShrink: 0 }} />
              </button>
            ))
          )}
        </div>

        {/* Destination Indicator */}
        <div
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 8,
            flexWrap: "wrap",
          }}
        >
          <span style={{ fontSize: 12, color: "var(--text-muted)" }}>{strings.destination}:</span>
          <span className="badge-pill mono-time">{destinationDisplay}</span>
        </div>

        {isSameFolderParent && (
          <div style={{ fontSize: 12, color: "var(--text-muted)" }}>{strings.alreadyHereHint}</div>
        )}

        <div className="modal-footer" style={{ marginTop: 4 }}>
          <button type="button" className="btn" onClick={onClose}>
            {strings.cancel}
          </button>
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy || isSameFolderParent}
            onClick={async () => {
              setError(null);
              try {
                await onConfirmMove(browsePath);
              } catch {
                setError(isId ? "Gagal memindahkan." : "Failed to move.");
              }
            }}
          >
            {busy ? strings.moving : primaryLabel}
          </button>
        </div>
      </div>
    </div>
  );
}
