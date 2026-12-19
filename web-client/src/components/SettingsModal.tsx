import { useState } from "react";
import type { AppLanguage, WebStrings } from "../i18n";
import {
  loadSubtitleDefaults,
  saveSubtitleDefaults,
  type DefaultAspectMode,
  type WebAppSettings,
} from "../settings";
import { IconClose, IconMoon, IconSun } from "./Icons";

interface SettingsModalProps {
  settings: WebAppSettings;
  strings: WebStrings;
  theme: "light" | "dark";
  onChangeTheme: (next: "light" | "dark") => void;
  onChangeSettings: (next: WebAppSettings) => void;
  onResetHistory: () => Promise<void>;
  onClose: () => void;
}

const SPEED_OPTIONS = [0.75, 1.0, 1.25, 1.5, 2.0];
const SEEK_OPTIONS = [5, 10, 15, 30];
const ASPECT_OPTIONS: Array<{ id: DefaultAspectMode; label: string }> = [
  { id: "fit", label: "Fit" },
  { id: "crop", label: "Crop" },
  { id: "stretch", label: "Stretch" },
  { id: "16-9", label: "16:9" },
  { id: "4-3", label: "4:3" },
];
const SUB_SIZES = [15, 19, 23, 28];
const SUB_OPACITIES = [
  { value: 0, label: "0%" },
  { value: 0.45, label: "45%" },
  { value: 0.78, label: "78%" },
  { value: 1.0, label: "100%" },
];

export function SettingsModal({
  settings,
  strings,
  theme,
  onChangeTheme,
  onChangeSettings,
  onResetHistory,
  onClose,
}: SettingsModalProps) {
  const [subPrefs, setSubPrefs] = useState(loadSubtitleDefaults);
  const [confirmReset, setConfirmReset] = useState(false);
  const [resetting, setResetting] = useState(false);

  const sectionCardStyle: React.CSSProperties = {
    border: "1px solid var(--border-hairline)",
    borderRadius: "var(--radius-lg)",
    background: "var(--bg-surface-card)",
    padding: 14,
    display: "flex",
    flexDirection: "column",
    gap: 12,
  };

  const sectionTitleStyle: React.CSSProperties = {
    fontSize: 11,
    fontWeight: 600,
    letterSpacing: "0.06em",
    color: "var(--text-muted)",
    textTransform: "uppercase",
  };

  const rowStyle: React.CSSProperties = {
    display: "flex",
    alignItems: "center",
    justifyContent: "space-between",
    gap: 12,
  };

  function updateSub(patch: Partial<typeof subPrefs>) {
    setSubPrefs(saveSubtitleDefaults(patch));
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal-card"
        style={{ maxWidth: 540, maxHeight: "86vh", overflowY: "auto" }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="modal-header">
          <h2 className="modal-title">{strings.settingsTitle}</h2>
          <button className="btn-icon" onClick={onClose} aria-label="Close">
            <IconClose size={16} />
          </button>
        </div>

        <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
          {/* 1. General & Language */}
          <div style={sectionCardStyle}>
            <span style={sectionTitleStyle}>{strings.settingsGeneralSection}</span>

            <div style={rowStyle}>
              <div>
                <div style={{ fontWeight: 600, fontSize: 14 }}>{strings.settingsLanguage}</div>
                <div style={{ fontSize: 12, color: "var(--text-muted)", marginTop: 2 }}>
                  {strings.settingsLanguageNote}
                </div>
              </div>
              <div className="nav-pill-group" style={{ flexShrink: 0 }}>
                {(
                  [
                    ["id", "Indonesia"],
                    ["en", "English"],
                  ] as Array<[AppLanguage, string]>
                ).map(([code, label]) => (
                  <button
                    key={code}
                    type="button"
                    className={settings.language === code ? "nav-pill-btn active" : "nav-pill-btn"}
                    onClick={() => onChangeSettings({ ...settings, language: code })}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>

            <div style={{ height: 1, background: "var(--border-hairline-soft)" }} />

            <div style={rowStyle}>
              <div style={{ fontWeight: 600, fontSize: 14 }}>{strings.settingsAppearance}</div>
              <div className="nav-pill-group">
                <button
                  type="button"
                  className={theme === "light" ? "nav-pill-btn active" : "nav-pill-btn"}
                  onClick={() => onChangeTheme("light")}
                >
                  <IconSun size={13} />
                  {strings.light}
                </button>
                <button
                  type="button"
                  className={theme === "dark" ? "nav-pill-btn active" : "nav-pill-btn"}
                  onClick={() => onChangeTheme("dark")}
                >
                  <IconMoon size={13} />
                  {strings.dark}
                </button>
              </div>
            </div>
          </div>

          {/* 2. Video Player */}
          <div style={sectionCardStyle}>
            <span style={sectionTitleStyle}>{strings.settingsPlaybackSection}</span>

            <div>
              <div style={{ fontWeight: 600, fontSize: 14, marginBottom: 8 }}>
                {strings.settingsDefaultSpeed}
              </div>
              <div className="chip-wrap">
                {SPEED_OPTIONS.map((spd) => (
                  <button
                    key={spd}
                    type="button"
                    className={
                      Math.abs(settings.defaultSpeed - spd) < 0.01 ? "btn btn-primary" : "btn"
                    }
                    style={{ height: 30, fontSize: 12, padding: "0 11px" }}
                    onClick={() => onChangeSettings({ ...settings, defaultSpeed: spd })}
                  >
                    <span className="mono-time">{spd}x</span>
                  </button>
                ))}
              </div>
            </div>

            <div>
              <div style={{ fontWeight: 600, fontSize: 14, marginBottom: 8 }}>
                {strings.settingsSeekStep}
              </div>
              <div className="chip-wrap">
                {SEEK_OPTIONS.map((sec) => (
                  <button
                    key={sec}
                    type="button"
                    className={settings.seekStepSec === sec ? "btn btn-primary" : "btn"}
                    style={{ height: 30, fontSize: 12, padding: "0 11px" }}
                    onClick={() => onChangeSettings({ ...settings, seekStepSec: sec })}
                  >
                    <span className="mono-time">±{sec}s</span>
                  </button>
                ))}
              </div>
            </div>

            <div>
              <div style={{ fontWeight: 600, fontSize: 14, marginBottom: 8 }}>
                {strings.settingsDefaultAspect}
              </div>
              <div className="chip-wrap">
                {ASPECT_OPTIONS.map((opt) => (
                  <button
                    key={opt.id}
                    type="button"
                    className={settings.defaultAspect === opt.id ? "btn btn-primary" : "btn"}
                    style={{ height: 30, fontSize: 12, padding: "0 11px" }}
                    onClick={() => onChangeSettings({ ...settings, defaultAspect: opt.id })}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            </div>

            <div style={{ height: 1, background: "var(--border-hairline-soft)" }} />

            <div style={rowStyle}>
              <div>
                <div style={{ fontWeight: 600, fontSize: 14 }}>{strings.settingsAutoPlayNext}</div>
                <div style={{ fontSize: 12, color: "var(--text-muted)", marginTop: 2 }}>
                  {strings.settingsAutoPlayNextDesc}
                </div>
              </div>
              <button
                type="button"
                className={settings.autoPlayNext ? "btn btn-primary" : "btn"}
                style={{ height: 30, fontSize: 12, padding: "0 12px", flexShrink: 0 }}
                onClick={() =>
                  onChangeSettings({ ...settings, autoPlayNext: !settings.autoPlayNext })
                }
              >
                {settings.autoPlayNext ? strings.enabled : strings.disabled}
              </button>
            </div>

            <div style={rowStyle}>
              <div>
                <div style={{ fontWeight: 600, fontSize: 14 }}>
                  {strings.settingsResumePosition}
                </div>
                <div style={{ fontSize: 12, color: "var(--text-muted)", marginTop: 2 }}>
                  {strings.settingsResumePositionDesc}
                </div>
              </div>
              <button
                type="button"
                className={settings.resumeLastPosition ? "btn btn-primary" : "btn"}
                style={{ height: 30, fontSize: 12, padding: "0 12px", flexShrink: 0 }}
                onClick={() =>
                  onChangeSettings({
                    ...settings,
                    resumeLastPosition: !settings.resumeLastPosition,
                  })
                }
              >
                {settings.resumeLastPosition ? strings.enabled : strings.disabled}
              </button>
            </div>
          </div>

          {/* 3. Subtitle Defaults */}
          <div style={sectionCardStyle}>
            <span style={sectionTitleStyle}>{strings.settingsSubtitleSection}</span>

            <div style={rowStyle}>
              <div style={{ fontWeight: 600, fontSize: 14 }}>{strings.settingsSubFontSize}</div>
              <div className="chip-wrap">
                {SUB_SIZES.map((sz) => (
                  <button
                    key={sz}
                    type="button"
                    className={Math.abs(subPrefs.fontSizePx - sz) <= 1 ? "btn btn-primary" : "btn"}
                    style={{ height: 28, fontSize: 12, padding: "0 9px" }}
                    onClick={() => updateSub({ fontSizePx: sz })}
                  >
                    <span className="mono-time">{sz}px</span>
                  </button>
                ))}
              </div>
            </div>

            <div style={rowStyle}>
              <div style={{ fontWeight: 600, fontSize: 14 }}>{strings.settingsSubBgOpacity}</div>
              <div className="chip-wrap">
                {SUB_OPACITIES.map((op) => (
                  <button
                    key={op.label}
                    type="button"
                    className={
                      Math.abs(subPrefs.bgOpacity - op.value) < 0.08 ? "btn btn-primary" : "btn"
                    }
                    style={{ height: 28, fontSize: 12, padding: "0 9px" }}
                    onClick={() => updateSub({ bgOpacity: op.value })}
                  >
                    <span className="mono-time">{op.label}</span>
                  </button>
                ))}
              </div>
            </div>

            <div style={rowStyle}>
              <div style={{ fontWeight: 600, fontSize: 14 }}>{strings.settingsSubOutline}</div>
              <button
                type="button"
                className={subPrefs.outline ? "btn btn-primary" : "btn"}
                style={{ height: 30, fontSize: 12, padding: "0 12px" }}
                onClick={() => updateSub({ outline: !subPrefs.outline })}
              >
                {subPrefs.outline ? strings.enabled : strings.disabled}
              </button>
            </div>
          </div>

          {/* 4. Library & History */}
          <div style={sectionCardStyle}>
            <span style={sectionTitleStyle}>{strings.settingsLibrarySection}</span>
            {!confirmReset ? (
              <button
                type="button"
                className="btn btn-danger"
                style={{ alignSelf: "flex-start" }}
                onClick={() => setConfirmReset(true)}
              >
                {strings.resetWatchHistory}
              </button>
            ) : (
              <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                <span style={{ fontSize: 13, color: "var(--color-error)" }}>
                  {strings.resetHistoryBody}
                </span>
                <div style={{ display: "flex", gap: 8 }}>
                  <button type="button" className="btn" onClick={() => setConfirmReset(false)}>
                    {strings.cancel}
                  </button>
                  <button
                    type="button"
                    className="btn btn-danger"
                    disabled={resetting}
                    onClick={async () => {
                      setResetting(true);
                      try {
                        await onResetHistory();
                        setConfirmReset(false);
                      } finally {
                        setResetting(false);
                      }
                    }}
                  >
                    {resetting ? "..." : strings.resetAllHistory}
                  </button>
                </div>
              </div>
            )}
          </div>

          {/* 5. About */}
          <div style={sectionCardStyle}>
            <span style={sectionTitleStyle}>{strings.settingsAboutSection}</span>
            <div style={{ fontSize: 13, color: "var(--text-muted)" }}>
              {strings.settingsAboutDesc}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
