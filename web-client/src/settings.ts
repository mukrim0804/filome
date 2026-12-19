import type { AppLanguage } from "./i18n";

export type DefaultAspectMode = "fit" | "crop" | "stretch" | "16-9" | "4-3";

export interface WebAppSettings {
  language: AppLanguage;
  defaultSpeed: number;
  seekStepSec: number;
  autoPlayNext: boolean;
  resumeLastPosition: boolean;
  defaultAspect: DefaultAspectMode;
}

export interface SubtitleDefaultPrefs {
  fontSizePx: number;
  bgOpacity: number;
  outline: boolean;
}

const SETTINGS_KEY = "filome-web-settings";
const SUB_STYLE_KEY = "filome-sub-style";

function detectDefaultLanguage(): AppLanguage {
  try {
    const lang = (navigator.language || "").toLowerCase();
    if (lang.startsWith("en")) return "en";
  } catch {
    // ignore
  }
  return "id";
}

export const DEFAULT_WEB_SETTINGS: WebAppSettings = {
  language: detectDefaultLanguage(),
  defaultSpeed: 1.0,
  seekStepSec: 10,
  autoPlayNext: true,
  resumeLastPosition: true,
  defaultAspect: "fit",
};

export function loadWebSettings(): WebAppSettings {
  try {
    const raw = window.localStorage.getItem(SETTINGS_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<WebAppSettings>;
      return {
        ...DEFAULT_WEB_SETTINGS,
        ...parsed,
        language: parsed.language === "en" || parsed.language === "id" ? parsed.language : DEFAULT_WEB_SETTINGS.language,
      };
    }
  } catch {
    // ignore
  }
  return { ...DEFAULT_WEB_SETTINGS };
}

export function saveWebSettings(next: WebAppSettings): void {
  try {
    window.localStorage.setItem(SETTINGS_KEY, JSON.stringify(next));
  } catch {
    // ignore
  }
}

export function loadSubtitleDefaults(): SubtitleDefaultPrefs {
  try {
    const raw = window.localStorage.getItem(SUB_STYLE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<SubtitleDefaultPrefs>;
      return {
        fontSizePx: typeof parsed.fontSizePx === "number" ? parsed.fontSizePx : 19,
        bgOpacity: typeof parsed.bgOpacity === "number" ? parsed.bgOpacity : 0.78,
        outline: typeof parsed.outline === "boolean" ? parsed.outline : true,
      };
    }
  } catch {
    // ignore
  }
  return { fontSizePx: 19, bgOpacity: 0.78, outline: true };
}

export function saveSubtitleDefaults(patch: Partial<SubtitleDefaultPrefs>): SubtitleDefaultPrefs {
  let existing: Record<string, unknown> = {
    fontSizePx: 19,
    verticalOffsetPx: 0,
    textColor: "#ffffff",
    bgColor: "#101010",
    bgOpacity: 0.78,
    outline: true,
  };
  try {
    const raw = window.localStorage.getItem(SUB_STYLE_KEY);
    if (raw) existing = { ...existing, ...(JSON.parse(raw) as Record<string, unknown>) };
    const merged = { ...existing, ...patch };
    window.localStorage.setItem(SUB_STYLE_KEY, JSON.stringify(merged));
    return {
      fontSizePx: Number(merged.fontSizePx) || 19,
      bgOpacity: typeof merged.bgOpacity === "number" ? merged.bgOpacity : 0.78,
      outline: Boolean(merged.outline),
    };
  } catch {
    return loadSubtitleDefaults();
  }
}
