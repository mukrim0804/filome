import { type ChangeEvent, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api, isFirefoxBrowser } from "../api";
import { containerLabel, formatBytes, formatTime, shortCodecName } from "../format";
import { loadWebSettings, type WebAppSettings } from "../settings";
import type { MediaItem, SubtitleTrack, WatchProgress } from "../types";
import { getActiveCueTexts, parseSubtitleFile, type VttCue } from "../vtt";
import {
  IconAspect,
  IconBack,
  IconCheck,
  IconClose,
  IconDownload,
  IconExternal,
  IconForward10,
  IconFullscreen,
  IconLock,
  IconMore,
  IconMute,
  IconNext,
  IconPause,
  IconPip,
  IconPlay,
  IconPrev,
  IconRepeat,
  IconRewind10,
  IconSpeed,
  IconSubtitles,
  IconTimer,
  IconUnlock,
  IconVolume,
} from "./Icons";

interface PlayerViewProps {
  media: MediaItem;
  siblingEpisodes: MediaItem[];
  settings?: WebAppSettings;
  onBack: () => void;
  onSelectMedia: (item: MediaItem) => void;
  onProgressSaved: (progress: WatchProgress) => void;
}

type ActivePanel = null | "speed" | "subtitle" | "audio" | "aspect" | "sleep" | "more";
type AspectMode = "fit" | "crop" | "stretch" | "16-9" | "4-3";

interface SubtitleStylePrefs {
  fontSizePx: number;
  verticalOffsetPx: number;
  textColor: string;
  bgColor: string;
  bgOpacity: number;
  outline: boolean;
}

const DEFAULT_SUB_STYLE: SubtitleStylePrefs = {
  fontSizePx: 19,
  verticalOffsetPx: 0,
  textColor: "#ffffff",
  bgColor: "#101010",
  bgOpacity: 0.78,
  outline: true,
};

function loadSubStyle(): SubtitleStylePrefs {
  try {
    const raw = window.localStorage.getItem("filome-sub-style");
    if (raw) return { ...DEFAULT_SUB_STYLE, ...(JSON.parse(raw) as Partial<SubtitleStylePrefs>) };
  } catch {
    // ignore storage errors
  }
  return DEFAULT_SUB_STYLE;
}

function hexToRgba(hex: string, alpha: number): string {
  if (hex === "transparent" || alpha <= 0) return "transparent";
  const cleaned = hex.replace("#", "");
  if (cleaned.length !== 6) return `rgba(16, 16, 16, ${alpha})`;
  const r = parseInt(cleaned.slice(0, 2), 16);
  const g = parseInt(cleaned.slice(2, 4), 16);
  const b = parseInt(cleaned.slice(4, 6), 16);
  return `rgba(${r}, ${g}, ${b}, ${alpha})`;
}

const ASPECT_OPTIONS: Array<{ id: AspectMode; label: string }> = [
  { id: "fit", label: "Fit (Default)" },
  { id: "crop", label: "Crop / Fill" },
  { id: "stretch", label: "Stretch" },
  { id: "16-9", label: "16:9" },
  { id: "4-3", label: "4:3" },
];

const SPEED_PRESETS = [0.5, 1.0, 1.25, 1.5, 2.0, 3.0];
const TEXT_COLOR_SWATCHES = ["#ffffff", "#fde047", "#38bdf8", "#4ade80"];
const BG_COLOR_SWATCHES = ["#101010", "#1e293b", "#000000", "transparent"];

export function PlayerView({
  media,
  siblingEpisodes,
  settings,
  onBack,
  onSelectMedia,
  onProgressSaved,
}: PlayerViewProps) {
  const effectiveSettings = useMemo(() => settings ?? loadWebSettings(), [settings]);
  const settingsRef = useRef(effectiveSettings);
  settingsRef.current = effectiveSettings;
  const seekStepSec = effectiveSettings.seekStepSec;
  const stageRef = useRef<HTMLDivElement | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const seekBarRef = useRef<HTMLDivElement | null>(null);
  const subFileInputRef = useRef<HTMLInputElement | null>(null);

  const sessionIdRef = useRef<string | null>(null);
  const initialResumeAppliedRef = useRef(false);
  const resumeTargetMsRef = useRef(0);
  const resumeFallbackUsedRef = useRef(false);
  const resumeWatchdogRef = useRef<number | null>(null);

  const audioBaseSecRef = useRef(0);
  const audioLoadedRef = useRef(false);
  const audioDebounceTimerRef = useRef<number | null>(null);
  const audioSyncUnlockTimerRef = useRef<number | null>(null);
  const waitingForAudioSyncRef = useRef(false);
  const resumeVideoAfterAudioRef = useRef(false);
  const lastAudioResyncAtRef = useRef(0);

  const hasUnsavedChangeRef = useRef(false);
  const ignoringProgrammaticSeekRef = useRef(false);
  const lastSyncedUpdatedAtRef = useRef(0);
  const hideTimerRef = useRef<number | null>(null);
  const osdTimerRef = useRef<number | null>(null);
  const switchTimerRef = useRef<number | null>(null);
  const autoPlayOnLoadRef = useRef(false);
  const hasLoadedOnceRef = useRef(false);
  const mediaRef = useRef(media);
  mediaRef.current = media;
  const detailsDurationMsRef = useRef(media.durationMs);
  const onProgressSavedRef = useRef(onProgressSaved);
  onProgressSavedRef.current = onProgressSaved;

  const [details, setDetails] = useState<MediaItem>(media);
  detailsDurationMsRef.current = details.durationMs;
  // Start unmounted (null) so the bootstrap effect mounts one fresh <video> with intact src,
  // never wiped by an initial releaseVideoSocket() call.
  const [activeStreamId, setActiveStreamId] = useState<string | null>(null);
  const [streamMountKey, setStreamMountKey] = useState(0);
  const [subtitles, setSubtitles] = useState<SubtitleTrack[]>([]);
  const [activeSubId, setActiveSubId] = useState<string>("");
  const [localSubName, setLocalSubName] = useState<string | null>(null);
  const [parsedCues, setParsedCues] = useState<VttCue[]>([]);
  const [subLoading, setSubLoading] = useState(false);

  // Full Subtitle Customization & Timing Controls
  const [subDelaySec, setSubDelaySec] = useState(0);
  const [subSpeed, setSubSpeed] = useState(1.0);
  const [subStyle, setSubStyle] = useState<SubtitleStylePrefs>(loadSubStyle);

  const [syncLabel, setSyncLabel] = useState<string>("Ready");
  const [playbackError, setPlaybackError] = useState<string | null>(null);
  const [companionAudioFailed, setCompanionAudioFailed] = useState(false);

  // 5-Layer UI State
  const [controlsVisible, setControlsVisible] = useState(true);
  const [isPlaying, setIsPlaying] = useState(false);
  const [currentTimeSec, setCurrentTimeSec] = useState(0);
  const [durationSec, setDurationSec] = useState(media.durationMs > 0 ? media.durationMs / 1000 : 0);
  const [bufferedPct, setBufferedPct] = useState(0);
  const [showRemaining, setShowRemaining] = useState(false);
  const [isDraggingSeek, setIsDraggingSeek] = useState(false);
  const [scrubTargetSec, setScrubTargetSec] = useState<number | null>(null);
  const [hoverSeekPreview, setHoverSeekPreview] = useState<{ sec: number; pct: number } | null>(null);
  const scrubTargetSecRef = useRef<number | null>(null);
  const isDraggingSeekRef = useRef(false);
  isDraggingSeekRef.current = isDraggingSeek;
  const [locked, setLocked] = useState(false);
  const [showUnlockPill, setShowUnlockPill] = useState(false);
  const [volume, setVolume] = useState(1);
  const [muted, setMuted] = useState(false);
  const [playbackRate, setPlaybackRate] = useState(() => effectiveSettings.defaultSpeed);
  const [loop, setLoop] = useState(false);
  const [aspectMode, setAspectMode] = useState<AspectMode>(() => effectiveSettings.defaultAspect);
  const [activePanel, setActivePanel] = useState<ActivePanel>(null);
  const [osd, setOsd] = useState<{ label: string; pct?: number } | null>(null);

  // Sleep Timer state
  const [sleepDigits, setSleepDigits] = useState("");
  const [sleepFinishVideo, setSleepFinishVideo] = useState(false);
  const [sleepRemainingSec, setSleepRemainingSec] = useState<number | null>(null);

  const currentIdx = useMemo(
    () => siblingEpisodes.findIndex((ep) => ep.id === media.id),
    [siblingEpisodes, media.id],
  );
  const prevEpisode = currentIdx > 0 ? siblingEpisodes[currentIdx - 1] : null;
  const nextEpisode =
    currentIdx >= 0 && currentIdx < siblingEpisodes.length - 1
      ? siblingEpisodes[currentIdx + 1]
      : null;

  const codec = details.codecInfo;
  const useCompanionAudio = Boolean(
    codec && !codec.browserAudioLikelySupported && !companionAudioFailed,
  );
  const pipSupported = typeof document !== "undefined" && Boolean(document.pictureInPictureEnabled);

  const updateSubStyle = useCallback((patch: Partial<SubtitleStylePrefs>) => {
    setSubStyle((prev) => {
      const next = { ...prev, ...patch };
      try {
        window.localStorage.setItem("filome-sub-style", JSON.stringify(next));
      } catch {
        // ignore
      }
      return next;
    });
  }, []);

  const showOsd = useCallback((label: string, pct?: number) => {
    setOsd({ label, pct });
    if (osdTimerRef.current) window.clearTimeout(osdTimerRef.current);
    osdTimerRef.current = window.setTimeout(() => setOsd(null), 1200);
  }, []);

  const revealControls = useCallback(() => {
    setControlsVisible(true);
    if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
    hideTimerRef.current = window.setTimeout(() => {
      const video = videoRef.current;
      if (video && !video.paused && !activePanel && !isDraggingSeekRef.current) {
        setControlsVisible(false);
      }
    }, 3600);
  }, [activePanel]);

  const clearResumeWatchdog = useCallback(() => {
    if (resumeWatchdogRef.current) {
      window.clearTimeout(resumeWatchdogRef.current);
      resumeWatchdogRef.current = null;
    }
  }, []);

  const stopCompanionAudio = useCallback(() => {
    if (audioDebounceTimerRef.current) {
      window.clearTimeout(audioDebounceTimerRef.current);
      audioDebounceTimerRef.current = null;
    }
    if (audioSyncUnlockTimerRef.current) {
      window.clearTimeout(audioSyncUnlockTimerRef.current);
      audioSyncUnlockTimerRef.current = null;
    }
    waitingForAudioSyncRef.current = false;
    resumeVideoAfterAudioRef.current = false;
    const audio = audioRef.current;
    if (!audio) return;
    audio.pause();
    audio.removeAttribute("src");
    audio.load();
    audioLoadedRef.current = false;
  }, []);

  /**
   * Synchronized companion audio loader: pauses video briefly while the new sample-aligned
   * WAV chunk buffers over Wi-Fi, then resumes video + audio together on the exact same millisecond.
   */
  const loadCompanionAudioAt = useCallback(
    (targetSec: number, shouldPlayAfterSync: boolean, immediate = false) => {
      const run = () => {
        const audio = audioRef.current;
        const video = videoRef.current;
        if (!audio) return;

        const safeSec = Math.max(0, targetSec);
        audioBaseSecRef.current = safeSec;
        audioLoadedRef.current = true;
        lastAudioResyncAtRef.current = Date.now();

        if (shouldPlayAfterSync && video && !video.paused) {
          waitingForAudioSyncRef.current = true;
          resumeVideoAfterAudioRef.current = true;
          video.pause();
        } else {
          waitingForAudioSyncRef.current = false;
          resumeVideoAfterAudioRef.current = shouldPlayAfterSync;
        }

        if (audioSyncUnlockTimerRef.current) {
          window.clearTimeout(audioSyncUnlockTimerRef.current);
        }
        // Safety valve: never leave video paused forever if audio fetch stalls > 2.5s
        audioSyncUnlockTimerRef.current = window.setTimeout(() => {
          if (waitingForAudioSyncRef.current) {
            waitingForAudioSyncRef.current = false;
            if (resumeVideoAfterAudioRef.current && videoRef.current) {
              resumeVideoAfterAudioRef.current = false;
              void videoRef.current.play().catch(() => {});
            }
          }
        }, 2500);

        audio.src = api.audioWavUrl(media.id, Math.floor(safeSec * 1000));
        if (video) {
          audio.volume = video.volume;
          audio.muted = video.muted;
          audio.playbackRate = video.playbackRate;
        }
        audio.load();
      };

      if (audioDebounceTimerRef.current) {
        window.clearTimeout(audioDebounceTimerRef.current);
        audioDebounceTimerRef.current = null;
      }
      if (immediate) {
        run();
      } else {
        audioDebounceTimerRef.current = window.setTimeout(run, 150);
      }
    },
    [media.id],
  );

  const pushProgress = useCallback(
    async (status?: "playing" | "paused", keepalive = false) => {
      const video = videoRef.current;
      if (!video) return;
      const positionMs = Math.max(0, Math.floor(video.currentTime * 1000));
      const durationMs =
        Number.isFinite(video.duration) && video.duration > 0
          ? Math.floor(video.duration * 1000)
          : details.durationMs;
      if (positionMs === 0 && durationMs === 0) return;

      hasUnsavedChangeRef.current = false;
      try {
        const saved = await api.updateProgress(
          media.id,
          {
            positionMs,
            durationMs,
            sessionId: sessionIdRef.current ?? undefined,
            status,
          },
          keepalive,
        );
        lastSyncedUpdatedAtRef.current = Math.max(lastSyncedUpdatedAtRef.current, saved.updatedAt);
        onProgressSaved(saved);
        setSyncLabel(
          saved.completed
            ? `Completed (${formatTime(saved.positionMs)})`
            : `Synced ${formatTime(saved.positionMs)}`,
        );
      } catch {
        hasUnsavedChangeRef.current = true;
      }
    },
    [details.durationMs, media.id, onProgressSaved],
  );

  // Fallback helper when resuming from last timestamp blanks or stalls decoder
  const fallbackRestartFromZero = useCallback(
    (reason: string) => {
      const video = videoRef.current;
      if (!video) return;
      clearResumeWatchdog();
      resumeFallbackUsedRef.current = true;
      resumeTargetMsRef.current = 0;
      initialResumeAppliedRef.current = true;
      setPlaybackError(null);
      stopCompanionAudio();
      ignoringProgrammaticSeekRef.current = true;
      video.currentTime = 0;
      setCurrentTimeSec(0);
      video.load();
      setSyncLabel("Restarted at 0:00");
      showOsd(reason);
    },
    [clearResumeWatchdog, showOsd, stopCompanionAudio],
  );

  // Apply initial resume safely ONLY once decoder surface has data (readyState >= 2)
  const applyPendingResumeIfReady = useCallback(() => {
    const video = videoRef.current;
    if (!video || initialResumeAppliedRef.current) return;
    const targetMs = resumeTargetMsRef.current;
    if (targetMs <= 3000) {
      initialResumeAppliedRef.current = true;
      return;
    }

    const durMs =
      Number.isFinite(video.duration) && video.duration > 0
        ? video.duration * 1000
        : detailsDurationMsRef.current;
    // Protect against corrupt / near-EOF resume timestamps causing a blank frame
    if (durMs > 0 && targetMs >= durMs - 3000) {
      initialResumeAppliedRef.current = true;
      resumeTargetMsRef.current = 0;
      setSyncLabel("Ready");
      return;
    }

    if (video.readyState < 2) return;

    initialResumeAppliedRef.current = true;
    ignoringProgrammaticSeekRef.current = true;
    try {
      video.currentTime = targetMs / 1000;
      setCurrentTimeSec(targetMs / 1000);
      // Watchdog: if seek stalls decoder blank for > 6s without advancing, fallback cleanly to 00:00
      clearResumeWatchdog();
      resumeWatchdogRef.current = window.setTimeout(() => {
        const v = videoRef.current;
        if (v && v.readyState < 2 && !resumeFallbackUsedRef.current) {
          fallbackRestartFromZero("Resume stalled — starting from 0:00");
        }
      }, 6000);
    } catch {
      fallbackRestartFromZero("Resume failed — starting from 0:00");
    }
  }, [clearResumeWatchdog, fallbackRestartFromZero]);

  // Helper to explicitly abort any active <video> HTTP Range connection so Chrome never saturates its 6-socket pool
  const releaseVideoSocket = useCallback(() => {
    const video = videoRef.current;
    if (!video) return;
    video.pause();
    video.removeAttribute("src");
    video.load();
  }, []);

  // Bootstrap stream, metadata, subtitles, progress, and session strictly per media.id (never re-runs when details update)
  useEffect(() => {
    const currentMedia = mediaRef.current;
    const isRapidSwitch = hasLoadedOnceRef.current;
    hasLoadedOnceRef.current = true;

    const controller = new AbortController();
    let cancelled = false;
    let subtitleListTimer: number | null = null;

    clearResumeWatchdog();
    if (switchTimerRef.current) {
      window.clearTimeout(switchTimerRef.current);
      switchTimerRef.current = null;
    }
    initialResumeAppliedRef.current = false;
    resumeTargetMsRef.current = 0;
    resumeFallbackUsedRef.current = false;
    sessionIdRef.current = null;
    hasUnsavedChangeRef.current = false;
    ignoringProgrammaticSeekRef.current = false;
    lastSyncedUpdatedAtRef.current = 0;
    stopCompanionAudio();

    // Unmount previous <video> during rapid Next/Prev so Chromium releases 100% of sockets & FFmpegDemuxer state
    if (isRapidSwitch) {
      releaseVideoSocket();
      setActiveStreamId(null);
    }

    setDetails(currentMedia);
    setSubtitles([]);
    setActiveSubId("");
    setLocalSubName(null);
    setParsedCues([]);
    setSubDelaySec(0);
    setSubSpeed(1.0);
    setSubLoading(false);
    setPlaybackError(null);
    setCompanionAudioFailed(false);
    setCurrentTimeSec(0);
    setDurationSec(currentMedia.durationMs > 0 ? currentMedia.durationMs / 1000 : 0);
    setBufferedPct(0);
    setIsPlaying(false);
    setSyncLabel("Loading...");

    function startEpisodeLoad() {
      if (cancelled) return;

      // Mount one fresh <video> element for the settled episode (nonce guarantees fresh DOM src)
      setActiveStreamId(currentMedia.id);
      setStreamMountKey((k) => k + 1);

      // Independent non-blocking fetches so slow probe/subtitles never block video playback or Ready state
      void api
        .getProgress(currentMedia.id, controller.signal)
        .then((p) => {
          if (cancelled) return;
          lastSyncedUpdatedAtRef.current = p.updatedAt;
          onProgressSavedRef.current(p);
          let startMs = 0;
          const knownDur = p.durationMs || currentMedia.durationMs;
          if (
            settingsRef.current.resumeLastPosition &&
            p.positionMs > 3000 &&
            !p.completed &&
            (knownDur <= 0 || p.positionMs < knownDur - 3000)
          ) {
            startMs = p.positionMs;
            resumeTargetMsRef.current = startMs;
            setSyncLabel(`Resumed ${formatTime(startMs)}`);
            applyPendingResumeIfReady();
          } else {
            setSyncLabel(p.completed ? "Watched" : "Ready");
          }
          void api
            .startSession(currentMedia.id, startMs, controller.signal)
            .then((session) => {
              if (!cancelled) sessionIdRef.current = session.id;
            })
            .catch(() => {});
        })
        .catch(() => {
          if (!cancelled) setSyncLabel("Ready");
        });

      void api
        .getMediaDetails(currentMedia.id, controller.signal)
        .then((meta) => {
          if (cancelled) return;
          setDetails(meta);
          if (meta.durationMs > 0) {
            setDurationSec((prev) => (prev > 0 ? prev : meta.durationMs / 1000));
          }
        })
        .catch(() => {});

      // Defer subtitle probing briefly so video Range stream & audio get first priority on HTTP/1.1 sockets
      subtitleListTimer = window.setTimeout(() => {
        if (cancelled) return;
        void api
          .getSubtitles(currentMedia.id, controller.signal)
          .then((subResp) => {
            if (cancelled) return;
            setSubtitles(subResp.tracks);
            if (subResp.tracks.length > 0) {
              setActiveSubId(subResp.tracks[0].id);
            }
          })
          .catch(() => {});
      }, 350);
    }

    // 400ms settle window on Next/Prev ensures rapid skipping (1->10 or 10->3) opens ZERO intermediate sockets/probes
    if (isRapidSwitch) {
      switchTimerRef.current = window.setTimeout(() => {
        switchTimerRef.current = null;
        startEpisodeLoad();
      }, 400);
    } else {
      startEpisodeLoad();
    }

    return () => {
      cancelled = true;
      controller.abort();
      if (switchTimerRef.current) {
        window.clearTimeout(switchTimerRef.current);
        switchTimerRef.current = null;
      }
      if (subtitleListTimer) {
        window.clearTimeout(subtitleListTimer);
        subtitleListTimer = null;
      }
      clearResumeWatchdog();
      if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
      if (osdTimerRef.current) window.clearTimeout(osdTimerRef.current);
      stopCompanionAudio();
      const sid = sessionIdRef.current;
      const video = videoRef.current;
      const posMs = video ? Math.max(0, Math.floor(video.currentTime * 1000)) : undefined;
      const durMs =
        video && Number.isFinite(video.duration) && video.duration > 0
          ? Math.floor(video.duration * 1000)
          : undefined;
      if (sid) {
        const shouldCommitFinalPos = hasUnsavedChangeRef.current || Boolean(video && !video.paused);
        void api.closeSession(
          sid,
          shouldCommitFinalPos ? { positionMs: posMs, durationMs: durMs } : {},
          true,
        );
      }
      releaseVideoSocket();
    };
  }, [applyPendingResumeIfReady, clearResumeWatchdog, media.id, releaseVideoSocket, stopCompanionAudio]);

  // Kick off companion audio when codec info arrives mid-playback
  useEffect(() => {
    const video = videoRef.current;
    if (useCompanionAudio && video && !video.paused && !audioLoadedRef.current) {
      loadCompanionAudioAt(video.currentTime, true, true);
    }
  }, [useCompanionAudio, loadCompanionAudioAt]);

  // 5-second heartbeat + beforeunload + window focus pull-sync
  useEffect(() => {
    const timer = window.setInterval(() => {
      const video = videoRef.current;
      if (video && !video.paused && !video.ended) {
        void pushProgress("playing");
      }
    }, 5_000);

    const handleBeforeUnload = () => {
      const video = videoRef.current;
      if (hasUnsavedChangeRef.current || (video && !video.paused)) {
        void pushProgress("paused", true);
      }
    };

    const handleFocus = () => {
      const video = videoRef.current;
      if (!video || !video.paused || hasUnsavedChangeRef.current || waitingForAudioSyncRef.current) return;
      void api
        .getProgress(media.id)
        .then((latest) => {
          if (latest.updatedAt <= lastSyncedUpdatedAtRef.current) return;
          lastSyncedUpdatedAtRef.current = latest.updatedAt;
          onProgressSaved(latest);
          if (
            !latest.completed &&
            latest.positionMs > 0 &&
            Math.abs(video.currentTime * 1000 - latest.positionMs) > 2000
          ) {
            ignoringProgrammaticSeekRef.current = true;
            video.currentTime = latest.positionMs / 1000;
            setCurrentTimeSec(latest.positionMs / 1000);
            setSyncLabel(`Synced ${formatTime(latest.positionMs)}`);
          } else if (latest.completed) {
            setSyncLabel(`Completed (${formatTime(latest.positionMs)})`);
          }
        })
        .catch(() => {});
    };

    window.addEventListener("beforeunload", handleBeforeUnload);
    window.addEventListener("focus", handleFocus);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener("beforeunload", handleBeforeUnload);
      window.removeEventListener("focus", handleFocus);
    };
  }, [media.id, onProgressSaved, pushProgress]);

  // Sleep Timer countdown
  useEffect(() => {
    if (sleepRemainingSec === null) return;
    if (sleepRemainingSec <= 0) {
      if (!sleepFinishVideo) {
        videoRef.current?.pause();
        audioRef.current?.pause();
        void pushProgress("paused");
        showOsd("Sleep timer paused");
        setSleepRemainingSec(null);
      }
      return;
    }
    const id = window.setInterval(() => {
      setSleepRemainingSec((prev) => (prev !== null ? prev - 1 : null));
    }, 1000);
    return () => window.clearInterval(id);
  }, [sleepRemainingSec, sleepFinishVideo, pushProgress, showOsd]);

  const activeTrack = subtitles.find((t) => t.id === activeSubId) ?? null;

  // Always suppress browser-native textTracks (including Chromium's built-in MKV demuxer tracks)
  const suppressNativeTextTracks = useCallback(() => {
    const video = videoRef.current;
    if (!video) return;
    for (let i = 0; i < video.textTracks.length; i++) {
      if (video.textTracks[i].mode !== "disabled") {
        video.textTracks[i].mode = "disabled";
      }
    }
  }, []);

  useEffect(() => {
    const video = videoRef.current;
    if (!video) return;
    suppressNativeTextTracks();
    video.textTracks.addEventListener("addtrack", suppressNativeTextTracks);
    video.textTracks.addEventListener("change", suppressNativeTextTracks);
    return () => {
      video.textTracks.removeEventListener("addtrack", suppressNativeTextTracks);
      video.textTracks.removeEventListener("change", suppressNativeTextTracks);
    };
  }, [activeStreamId, suppressNativeTextTracks]);

  // Fetch server WebVTT track whenever a non-local track is selected (settled + aborted cleanly on switch)
  useEffect(() => {
    if (activeSubId === "__local__") return;
    if (!activeTrack) {
      setParsedCues([]);
      setSubLoading(false);
      return;
    }

    const controller = new AbortController();
    let cancelled = false;
    setSubLoading(true);
    setParsedCues([]);
    const timer = window.setTimeout(() => {
      if (cancelled) return;
      fetch(activeTrack.url, { credentials: "same-origin", signal: controller.signal })
        .then((res) => (res.ok ? res.text() : ""))
        .then((text) => {
          if (!cancelled) {
            setParsedCues(text ? parseSubtitleFile(text, activeTrack.format) : []);
            setSubLoading(false);
          }
        })
        .catch(() => {
          if (!cancelled) {
            setParsedCues([]);
            setSubLoading(false);
          }
        });
    }, 250);

    return () => {
      cancelled = true;
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [activeSubId, activeTrack]);

  // Manual local subtitle file picker (.srt / .vtt / .ass / .ssa with UTF-8 decoding)
  const handleImportLocalSubtitle = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    try {
      const buf = await file.arrayBuffer();
      const text = new TextDecoder("utf-8", { fatal: false }).decode(buf);
      const cues = parseSubtitleFile(text, file.name);
      setLocalSubName(file.name);
      setParsedCues(cues);
      setActiveSubId("__local__");
      showOsd(`Loaded ${file.name} (${cues.length} lines)`);
    } catch {
      showOsd("Could not parse subtitle file");
    }
  };

  // High-precision 100ms clock while playing with active subtitles
  useEffect(() => {
    if (!isPlaying || !activeSubId || parsedCues.length === 0) return;
    const id = window.setInterval(() => {
      const video = videoRef.current;
      if (video && !video.paused && !isDraggingSeek) {
        setCurrentTimeSec(video.currentTime);
      }
    }, 100);
    return () => window.clearInterval(id);
  }, [isPlaying, activeSubId, parsedCues.length, isDraggingSeek]);

  const activeCueLines = useMemo(
    () => (activeSubId ? getActiveCueTexts(parsedCues, currentTimeSec, subDelaySec, subSpeed) : []),
    [activeSubId, parsedCues, currentTimeSec, subDelaySec, subSpeed],
  );

  // Control helpers
  const togglePlay = useCallback(() => {
    const video = videoRef.current;
    if (!video) return;
    if (video.paused) {
      void video.play().catch(() => {});
      showOsd("Play");
    } else {
      video.pause();
      showOsd("Pause");
    }
    revealControls();
  }, [revealControls, showOsd]);

  const seekBy = useCallback(
    (deltaSec: number) => {
      const video = videoRef.current;
      if (!video) return;
      const maxSec = Number.isFinite(video.duration) && video.duration > 0 ? video.duration : durationSec;
      const next = Math.max(0, Math.min(maxSec || Number.MAX_SAFE_INTEGER, video.currentTime + deltaSec));
      video.currentTime = next;
      setCurrentTimeSec(next);
      showOsd(`${deltaSec > 0 ? "+" : ""}${deltaSec}s · ${formatTime(next * 1000)}`);
      revealControls();
    },
    [durationSec, revealControls, showOsd],
  );

  const applySpeed = useCallback(
    (nextRate: number) => {
      const clamped = Math.max(0.25, Math.min(4.0, Math.round(nextRate * 20) / 20));
      setPlaybackRate(clamped);
      if (videoRef.current) videoRef.current.playbackRate = clamped;
      if (audioRef.current) audioRef.current.playbackRate = clamped;
      showOsd(`${clamped.toFixed(2).replace(/\.00$/, ".0")}x`);
    },
    [showOsd],
  );

  const applyVolume = useCallback(
    (nextVol: number) => {
      const clamped = Math.max(0, Math.min(1, nextVol));
      setVolume(clamped);
      setMuted(clamped === 0);
      if (videoRef.current) {
        videoRef.current.volume = clamped;
        videoRef.current.muted = clamped === 0;
      }
      if (audioRef.current) {
        audioRef.current.volume = clamped;
        audioRef.current.muted = clamped === 0;
      }
      showOsd(`Volume ${Math.round(clamped * 100)}%`, Math.round(clamped * 100));
    },
    [showOsd],
  );

  const toggleMute = useCallback(() => {
    const video = videoRef.current;
    if (!video) return;
    const nextMuted = !video.muted;
    video.muted = nextMuted;
    if (audioRef.current) audioRef.current.muted = nextMuted;
    setMuted(nextMuted);
    showOsd(nextMuted ? "Muted" : `Volume ${Math.round(video.volume * 100)}%`);
  }, [showOsd]);

  const toggleFullscreen = useCallback(() => {
    const target = stageRef.current;
    if (!target) return;
    if (document.fullscreenElement) {
      void document.exitFullscreen().catch(() => {});
    } else {
      void target.requestFullscreen().catch(() => {});
    }
  }, []);

  const togglePip = useCallback(() => {
    const video = videoRef.current;
    if (!video || !pipSupported) return;
    if (document.pictureInPictureElement) {
      void document.exitPictureInPicture().catch(() => {});
    } else {
      void video.requestPictureInPicture().catch(() => {});
    }
  }, [pipSupported]);

  const cycleAspect = useCallback(() => {
    const idx = ASPECT_OPTIONS.findIndex((o) => o.id === aspectMode);
    const next = ASPECT_OPTIONS[(idx + 1) % ASPECT_OPTIONS.length];
    setAspectMode(next.id);
    showOsd(next.label);
  }, [aspectMode, showOsd]);

  // Keyboard Shortcuts
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const tag = (e.target as HTMLElement | null)?.tagName;
      if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return;
      if (locked && e.key !== "Escape") return;

      switch (e.key) {
        case " ":
        case "k":
        case "K":
          e.preventDefault();
          togglePlay();
          break;
        case "ArrowLeft":
          e.preventDefault();
          seekBy(-5);
          break;
        case "ArrowRight":
          e.preventDefault();
          seekBy(5);
          break;
        case "j":
        case "J":
          e.preventDefault();
          seekBy(-seekStepSec);
          break;
        case "l":
        case "L":
          e.preventDefault();
          seekBy(seekStepSec);
          break;
        case "ArrowUp":
          e.preventDefault();
          applyVolume(volume + 0.1);
          break;
        case "ArrowDown":
          e.preventDefault();
          applyVolume(volume - 0.1);
          break;
        case "m":
        case "M":
          e.preventDefault();
          toggleMute();
          break;
        case "f":
        case "F":
          e.preventDefault();
          toggleFullscreen();
          break;
        case "c":
        case "C":
          e.preventDefault();
          setActivePanel((p) => (p === "subtitle" ? null : "subtitle"));
          setControlsVisible(true);
          break;
        case "a":
        case "A":
          e.preventDefault();
          setActivePanel((p) => (p === "audio" ? null : "audio"));
          setControlsVisible(true);
          break;
        case "[":
          e.preventDefault();
          applySpeed(playbackRate - 0.25);
          break;
        case "]":
          e.preventDefault();
          applySpeed(playbackRate + 0.25);
          break;
        case "r":
        case "R":
          e.preventDefault();
          applySpeed(1.0);
          break;
        case "p":
        case "P":
          e.preventDefault();
          togglePip();
          break;
        case "Escape":
          if (locked) setLocked(false);
          else if (activePanel) setActivePanel(null);
          break;
      }
    };

    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [
    activePanel,
    applySpeed,
    applyVolume,
    locked,
    playbackRate,
    seekBy,
    seekStepSec,
    toggleFullscreen,
    toggleMute,
    togglePip,
    togglePlay,
    volume,
  ]);

  const calcSeekAtClientX = useCallback(
    (clientX: number): { sec: number; pct: number } | null => {
      const bar = seekBarRef.current;
      if (!bar || durationSec <= 0) return null;
      const rect = bar.getBoundingClientRect();
      if (rect.width <= 0) return null;
      const ratio = Math.max(0, Math.min(1, (clientX - rect.left) / rect.width));
      return { sec: ratio * durationSec, pct: ratio * 100 };
    },
    [durationSec],
  );

  const commitSeekTarget = useCallback((targetSec: number) => {
    const video = videoRef.current;
    if (!video || !Number.isFinite(targetSec)) return;
    const clamped = Math.max(0, durationSec > 0 ? Math.min(durationSec, targetSec) : targetSec);
    video.currentTime = clamped;
    setCurrentTimeSec(clamped);
  }, [durationSec]);

  const isMkv =
    details.mimeType.includes("matroska") || details.fileName.toLowerCase().endsWith(".mkv");
  const firefoxMkv = isMkv && isFirefoxBrowser();

  const warningMessage = useMemo(() => {
    if (playbackError) return playbackError;
    if (codec && !codec.browserVideoLikelySupported) {
      return codec.note ?? "This video codec cannot be decoded directly by your browser.";
    }
    if (codec && !codec.browserAudioLikelySupported && companionAudioFailed) {
      return codec.note ?? "Host phone could not decode this audio track natively.";
    }
    if (firefoxMkv) {
      return "Firefox does not play MKV containers natively. Use Chrome/Edge or Open in VLC (.m3u).";
    }
    return null;
  }, [codec, companionAudioFailed, firefoxMkv, playbackError]);

  const displayedTimeSec = isDraggingSeek && scrubTargetSec !== null ? scrubTargetSec : currentTimeSec;
  const progressPct = durationSec > 0 ? Math.min(100, (displayedTimeSec / durationSec) * 100) : 0;
  const activeTooltip =
    isDraggingSeek && scrubTargetSec !== null && durationSec > 0
      ? { sec: scrubTargetSec, pct: progressPct }
      : hoverSeekPreview && durationSec > 0
        ? hoverSeekPreview
        : null;
  const formattedSleepInput = useMemo(() => {
    const padded = sleepDigits.padStart(4, "0").slice(-4);
    return `${Number(padded.slice(0, 2))}h ${padded.slice(2, 4)}m`;
  }, [sleepDigits]);

  const startSleepTimer = () => {
    const padded = sleepDigits.padStart(4, "0").slice(-4);
    const totalSec = Number(padded.slice(0, 2)) * 3600 + Number(padded.slice(2, 4)) * 60;
    if (totalSec > 0) {
      setSleepRemainingSec(totalSec);
      setActivePanel(null);
      showOsd(`Sleep ${formattedSleepInput}`);
    }
  };

  const baseSubtitleBottomPx =
    !locked && activePanel === "speed"
      ? 276
      : !locked && (controlsVisible || activePanel !== null)
        ? 144
        : 28;

  return (
    <div
      ref={stageRef}
      className="player-stage-root"
      onMouseMove={() => {
        if (!locked) revealControls();
      }}
    >
      {/* Hidden local subtitle file picker (.srt / .vtt / .ass) */}
      <input
        ref={subFileInputRef}
        type="file"
        accept=".srt,.vtt,.ass,.ssa,text/plain"
        style={{ display: "none" }}
        onChange={(e) => void handleImportLocalSubtitle(e)}
      />

      {/* Layer 0: Edge-to-Edge Video Surface */}
      <div
        className="player-viewport"
        onClick={() => {
          if (locked) {
            setShowUnlockPill(true);
            window.setTimeout(() => setShowUnlockPill(false), 2600);
            return;
          }
          if (activePanel) {
            setActivePanel(null);
            return;
          }
          togglePlay();
        }}
        onDoubleClick={() => {
          if (!locked) toggleFullscreen();
        }}
      >
        {activeStreamId ? (
        <video
          key={`${activeStreamId}-${streamMountKey}`}
          ref={videoRef}
          className={`player-video-el aspect-${aspectMode}`}
          src={api.streamUrl(activeStreamId)}
          playsInline
          loop={loop}
          preload="auto"
          onLoadedMetadata={() => {
            suppressNativeTextTracks();
            const video = videoRef.current;
            if (!video) return;
            if (Number.isFinite(video.duration) && video.duration > 0) {
              setDurationSec(video.duration);
            }
            video.playbackRate = playbackRate;
            video.volume = volume;
            video.muted = muted;
            applyPendingResumeIfReady();
          }}
          onCanPlay={() => {
            clearResumeWatchdog();
            suppressNativeTextTracks();
            setSyncLabel((prev) => (prev === "Loading..." ? "Ready" : prev));
            applyPendingResumeIfReady();
            if (autoPlayOnLoadRef.current && !waitingForAudioSyncRef.current) {
              autoPlayOnLoadRef.current = false;
              const video = videoRef.current;
              if (video && video.paused) {
                void video.play().catch(() => {});
              }
            }
          }}
          onPlay={() => {
            suppressNativeTextTracks();
            setIsPlaying(true);
            hasUnsavedChangeRef.current = true;
            revealControls();
            if (waitingForAudioSyncRef.current) return;
            const video = videoRef.current;
            const audio = audioRef.current;
            if (!useCompanionAudio || !video || !audio) return;
            const expected = video.currentTime - audioBaseSecRef.current;
            if (!audioLoadedRef.current || Math.abs(audio.currentTime - expected) > 0.6) {
              loadCompanionAudioAt(video.currentTime, true, true);
            } else {
              void audio.play().catch(() => {});
            }
          }}
          onPause={() => {
            if (waitingForAudioSyncRef.current) return;
            setIsPlaying(false);
            setControlsVisible(true);
            audioRef.current?.pause();
            if (hasUnsavedChangeRef.current) {
              void pushProgress("paused");
            }
          }}
          onWaiting={() => {
            if (!waitingForAudioSyncRef.current) {
              audioRef.current?.pause();
            }
          }}
          onPlaying={() => {
            clearResumeWatchdog();
            setIsPlaying(true);
            const video = videoRef.current;
            const audio = audioRef.current;
            if (
              useCompanionAudio &&
              !waitingForAudioSyncRef.current &&
              video &&
              audio &&
              audioLoadedRef.current &&
              audio.paused
            ) {
              void audio.play().catch(() => {});
            }
          }}
          onSeeked={() => {
            clearResumeWatchdog();
            const video = videoRef.current;
            if (ignoringProgrammaticSeekRef.current) {
              ignoringProgrammaticSeekRef.current = false;
              return;
            }
            if (useCompanionAudio && video) {
              // Debounced + locked audio sync prevents audio lag after skip
              loadCompanionAudioAt(video.currentTime, !video.paused, false);
            }
            hasUnsavedChangeRef.current = true;
            void pushProgress(video?.paused ? "paused" : "playing");
          }}
          onProgress={() => {
            const video = videoRef.current;
            if (!video || !video.buffered.length || !video.duration) return;
            const end = video.buffered.end(video.buffered.length - 1);
            setBufferedPct(Math.min(100, (end / video.duration) * 100));
          }}
          onTimeUpdate={() => {
            suppressNativeTextTracks();
            const video = videoRef.current;
            if (!video) return;
            if (!isDraggingSeek) setCurrentTimeSec(video.currentTime);
            if (!video.paused) hasUnsavedChangeRef.current = true;

            const audio = audioRef.current;
            if (
              !useCompanionAudio ||
              waitingForAudioSyncRef.current ||
              !audio ||
              video.paused ||
              audio.paused ||
              audio.readyState < 2
            ) {
              return;
            }
            const expected = video.currentTime - audioBaseSecRef.current;
            if (expected < 0) return;
            const drift = audio.currentTime - expected;
            if (Math.abs(drift) > 1.2 && Date.now() - lastAudioResyncAtRef.current > 3000) {
              loadCompanionAudioAt(video.currentTime, true, true);
            } else if (Math.abs(drift) > 0.08) {
              const adj = Math.min(0.06, Math.abs(drift) * 0.15);
              audio.playbackRate =
                drift > 0
                  ? Math.max(0.92, video.playbackRate - adj)
                  : Math.min(1.08, video.playbackRate + adj);
            } else if (audio.playbackRate !== video.playbackRate) {
              audio.playbackRate = video.playbackRate;
            }
          }}
          onEnded={() => {
            setIsPlaying(false);
            setControlsVisible(true);
            audioRef.current?.pause();
            hasUnsavedChangeRef.current = true;
            void pushProgress("paused");
            if (sleepRemainingSec !== null && sleepRemainingSec <= 0 && sleepFinishVideo) {
              setSleepRemainingSec(null);
              showOsd("Sleep timer ended");
              return;
            }
            if (!loop && settingsRef.current.autoPlayNext && nextEpisode) {
              releaseVideoSocket();
              stopCompanionAudio();
              setActiveStreamId(null);
              autoPlayOnLoadRef.current = true;
              onSelectMedia(nextEpisode);
            }
          }}
          onError={() => {
            // Ignore synthetic error fired when intentionally clearing src during rapid episode switch
            if (!videoRef.current?.getAttribute("src")) return;
            if (resumeTargetMsRef.current > 3000 && !resumeFallbackUsedRef.current) {
              fallbackRestartFromZero("Resume failed — starting from 0:00");
              return;
            }
            setPlaybackError(
              "Browser could not play this file format directly. Try Restart 0:00 or Open in VLC (.m3u).",
            );
          }}
        />
        ) : (
          <div className="player-osd-pill" role="status" aria-live="polite">
            <span className="player-osd-value">
              {hasLoadedOnceRef.current ? "Switching video..." : "Loading..."}
            </span>
          </div>
        )}

        {/* Layer 1: Custom Subtitle Overlay (lifts automatically + respects full Subtitle Studio customization) */}
        {activeSubId && activeCueLines.length > 0 && (
          <div
            className="player-subtitle-layer"
            style={{ bottom: `${baseSubtitleBottomPx + subStyle.verticalOffsetPx}px` }}
            aria-live="off"
          >
            <div
              className={subStyle.outline ? "player-subtitle-box outlined" : "player-subtitle-box"}
              style={{
                fontSize: `${subStyle.fontSizePx}px`,
                color: subStyle.textColor,
                backgroundColor: hexToRgba(subStyle.bgColor, subStyle.bgOpacity),
              }}
            >
              {activeCueLines.map((line, i) => (
                <div key={i} className="player-subtitle-line">
                  {line}
                </div>
              ))}
            </div>
          </div>
        )}

        <audio
          ref={audioRef}
          preload="auto"
          style={{ display: "none" }}
          onCanPlay={() => {
            if (audioSyncUnlockTimerRef.current) {
              window.clearTimeout(audioSyncUnlockTimerRef.current);
              audioSyncUnlockTimerRef.current = null;
            }
            const audio = audioRef.current;
            const video = videoRef.current;
            if (waitingForAudioSyncRef.current) {
              waitingForAudioSyncRef.current = false;
              if (resumeVideoAfterAudioRef.current && video && audio) {
                resumeVideoAfterAudioRef.current = false;
                // Re-anchor base sec right before simultaneous start (0ms A/V skew)
                audioBaseSecRef.current = video.currentTime;
                void audio.play().catch(() => {});
                void video.play().catch(() => {});
              }
            } else if (resumeVideoAfterAudioRef.current && audio) {
              resumeVideoAfterAudioRef.current = false;
              void audio.play().catch(() => {});
            }
          }}
          onError={() => {
            if (audioLoadedRef.current) {
              setCompanionAudioFailed(true);
              stopCompanionAudio();
              if (videoRef.current && videoRef.current.paused) {
                void videoRef.current.play().catch(() => {});
              }
            }
          }}
        />
      </div>

      {/* Screen Lock Unlock Pill */}
      {locked && showUnlockPill && (
        <button
          className="unlock-pill"
          onClick={() => {
            setLocked(false);
            revealControls();
          }}
        >
          <IconUnlock size={16} />
          Unlock Controls
        </button>
      )}

      {/* Layer 4: Center OSD Pill */}
      {osd && (
        <div className="player-osd-pill" role="status" aria-live="polite">
          <span className="player-osd-value">{osd.label}</span>
          {typeof osd.pct === "number" && (
            <div className="player-osd-bar">
              <div className="player-osd-bar-fill" style={{ width: `${osd.pct}%` }} />
            </div>
          )}
        </div>
      )}

      {/* Layer 2: Top Bar & Horizontal Quick-Shortcuts Strip */}
      {!locked && (
        <div className={controlsVisible || activePanel ? "player-top-overlay" : "player-top-overlay hidden"}>
          <div className="player-topbar">
            <button className="player-icon-btn" onClick={onBack} aria-label="Back to library">
              <IconBack size={20} />
            </button>
            <h1 className="player-video-title">{details.title}</h1>
            <span className="thumb-pill-dark mono-time" style={{ padding: "4px 8px" }}>
              {syncLabel}
            </span>
            {useCompanionAudio && (
              <span
                className="thumb-pill-dark"
                style={{
                  padding: "4px 8px",
                  border: "1px solid rgba(16, 185, 129, 0.5)",
                  color: "#34d399",
                }}
              >
                Live Audio Bridge
              </span>
            )}
            <button
              className={activePanel === "audio" ? "player-icon-btn active" : "player-icon-btn"}
              onClick={() => setActivePanel((p) => (p === "audio" ? null : "audio"))}
              aria-label="Audio and Codec Info"
              title="Audio & Tools (A)"
            >
              <IconVolume size={18} />
            </button>
            <button
              className={activePanel === "subtitle" ? "player-icon-btn active" : "player-icon-btn"}
              onClick={() => setActivePanel((p) => (p === "subtitle" ? null : "subtitle"))}
              aria-label="Subtitles"
              title="Subtitles & .srt (C)"
            >
              <IconSubtitles size={18} />
            </button>
            <button
              className={activePanel === "more" ? "player-icon-btn active" : "player-icon-btn"}
              onClick={() => setActivePanel((p) => (p === "more" ? null : "more"))}
              aria-label="More options"
              title="Overflow Menu"
            >
              <IconMore size={18} />
            </button>
          </div>

          <div className="player-shortcuts-strip">
            <button
              className={activePanel === "speed" || playbackRate !== 1 ? "shortcut-pill active" : "shortcut-pill"}
              onClick={() => setActivePanel((p) => (p === "speed" ? null : "speed"))}
            >
              <IconSpeed size={14} />
              <span className="mono-time">{playbackRate.toFixed(2).replace(/\.00$/, ".0")}x</span>
            </button>

            <button
              className={loop ? "shortcut-pill active" : "shortcut-pill"}
              onClick={() => {
                setLoop((v) => !v);
                showOsd(!loop ? "Loop On" : "Loop Off");
              }}
            >
              <IconRepeat size={14} />
              Loop
            </button>

            <button className={muted ? "shortcut-pill active" : "shortcut-pill"} onClick={toggleMute}>
              {muted ? <IconMute size={14} /> : <IconVolume size={14} />}
              {muted ? "Muted" : "Audio"}
            </button>

            <button
              className={aspectMode !== "fit" ? "shortcut-pill active" : "shortcut-pill"}
              onClick={() => setActivePanel((p) => (p === "aspect" ? null : "aspect"))}
            >
              <IconAspect size={14} />
              {ASPECT_OPTIONS.find((o) => o.id === aspectMode)?.label}
            </button>

            <button
              className={sleepRemainingSec !== null ? "shortcut-pill active" : "shortcut-pill"}
              onClick={() => setActivePanel((p) => (p === "sleep" ? null : "sleep"))}
            >
              <IconTimer size={14} />
              <span className="mono-time">
                {sleepRemainingSec !== null ? formatTime(Math.max(0, sleepRemainingSec) * 1000) : "Sleep"}
              </span>
            </button>

            {pipSupported && (
              <button className="shortcut-pill" onClick={togglePip}>
                <IconPip size={14} />
                PiP
              </button>
            )}

            <a className="shortcut-pill" href={api.playlistUrl(details.id)}>
              <IconExternal size={14} />
              VLC (.m3u)
            </a>
          </div>

          {warningMessage && (
            <div className="player-notice-inline" role="alert">
              <span>{warningMessage}</span>
              <div style={{ display: "flex", gap: 8 }}>
                <button
                  className="shortcut-pill"
                  onClick={() => fallbackRestartFromZero("Restarted from 0:00")}
                >
                  Restart 0:00
                </button>
                <a className="shortcut-pill active" href={api.playlistUrl(details.id)}>
                  Open in VLC
                </a>
                <a className="shortcut-pill" href={api.streamUrl(details.id)} download={details.fileName}>
                  Download
                </a>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Layer 3: Bottom Playback Controller */}
      {!locked && (
        <div
          className={controlsVisible || activePanel ? "player-bottom-overlay" : "player-bottom-overlay hidden"}
        >
          <div className="seek-row">
            <span className="seek-time">{formatTime(displayedTimeSec * 1000)}</span>

            <div
              ref={seekBarRef}
              className={isDraggingSeek ? "bookmark-seekbar dragging" : "bookmark-seekbar"}
              role="slider"
              aria-label="Seek timeline"
              aria-valuemin={0}
              aria-valuemax={Math.floor(durationSec)}
              aria-valuenow={Math.floor(displayedTimeSec)}
              onPointerDown={(e) => {
                const hit = calcSeekAtClientX(e.clientX);
                if (!hit) return;
                e.currentTarget.setPointerCapture(e.pointerId);
                if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
                setIsDraggingSeek(true);
                scrubTargetSecRef.current = hit.sec;
                setScrubTargetSec(hit.sec);
                setHoverSeekPreview(null);
              }}
              onPointerMove={(e) => {
                const hit = calcSeekAtClientX(e.clientX);
                if (!hit) return;
                if (isDraggingSeek) {
                  scrubTargetSecRef.current = hit.sec;
                  setScrubTargetSec(hit.sec);
                } else if (e.pointerType !== "touch") {
                  setHoverSeekPreview(hit);
                }
              }}
              onPointerLeave={() => {
                if (!isDraggingSeek) {
                  setHoverSeekPreview(null);
                }
              }}
              onPointerUp={(e) => {
                if (isDraggingSeek) {
                  if (e.currentTarget.hasPointerCapture(e.pointerId)) {
                    e.currentTarget.releasePointerCapture(e.pointerId);
                  }
                  const finalHit = calcSeekAtClientX(e.clientX);
                  const target = finalHit?.sec ?? scrubTargetSecRef.current;
                  scrubTargetSecRef.current = null;
                  setScrubTargetSec(null);
                  setIsDraggingSeek(false);
                  if (target !== null) {
                    commitSeekTarget(target);
                  }
                  revealControls();
                }
              }}
              onPointerCancel={(e) => {
                if (isDraggingSeek) {
                  if (e.currentTarget.hasPointerCapture(e.pointerId)) {
                    e.currentTarget.releasePointerCapture(e.pointerId);
                  }
                  scrubTargetSecRef.current = null;
                  setScrubTargetSec(null);
                  setIsDraggingSeek(false);
                  revealControls();
                }
              }}
            >
              {activeTooltip && (
                <div
                  className={isDraggingSeek ? "seek-tooltip active" : "seek-tooltip"}
                  style={{ left: `clamp(32px, ${activeTooltip.pct}%, calc(100% - 32px))` }}
                  aria-hidden="true"
                >
                  {formatTime(activeTooltip.sec * 1000)}
                </div>
              )}
              <div className="seek-track">
                <div className="seek-buffered" style={{ width: `${bufferedPct}%` }} />
                <div className="seek-progress" style={{ width: `${progressPct}%` }} />
                <div className="seek-thumb" style={{ left: `${progressPct}%` }} />
              </div>
            </div>

            <button
              className="seek-time seek-time-right"
              onClick={() => setShowRemaining((v) => !v)}
              title="Toggle total / remaining time"
            >
              {showRemaining && durationSec > 0
                ? `-${formatTime(Math.max(0, durationSec - displayedTimeSec) * 1000)}`
                : formatTime(durationSec * 1000)}
            </button>
          </div>

          <div className="transport-row">
            <div className="transport-group">
              <button
                className="player-icon-btn"
                onClick={() => {
                  setLocked(true);
                  setActivePanel(null);
                  setShowUnlockPill(true);
                  window.setTimeout(() => setShowUnlockPill(false), 1800);
                }}
                aria-label="Lock player controls"
                title="Lock controls"
              >
                <IconLock size={18} />
              </button>
            </div>

            <div className="transport-center">
              <button
                className="player-icon-btn"
                onClick={() => seekBy(-seekStepSec)}
                aria-label={`Rewind ${seekStepSec} seconds`}
                title={`-${seekStepSec}s (J)`}
              >
                <IconRewind10 size={20} seconds={seekStepSec} />
              </button>

              <button
                className="player-icon-btn"
                disabled={!prevEpisode}
                style={{ opacity: prevEpisode ? 1 : 0.3 }}
                onClick={() => {
                  if (!prevEpisode) return;
                  releaseVideoSocket();
                  stopCompanionAudio();
                  setActiveStreamId(null);
                  autoPlayOnLoadRef.current = true;
                  onSelectMedia(prevEpisode);
                }}
                aria-label="Previous video"
                title="Previous"
              >
                <IconPrev size={19} />
              </button>

              <button
                className="play-fab-circle"
                onClick={togglePlay}
                aria-label={isPlaying ? "Pause" : "Play"}
                title="Play/Pause (Space)"
              >
                {isPlaying ? <IconPause size={22} /> : <IconPlay size={22} />}
              </button>

              <button
                className="player-icon-btn"
                disabled={!nextEpisode}
                style={{ opacity: nextEpisode ? 1 : 0.3 }}
                onClick={() => {
                  if (!nextEpisode) return;
                  releaseVideoSocket();
                  stopCompanionAudio();
                  setActiveStreamId(null);
                  autoPlayOnLoadRef.current = true;
                  onSelectMedia(nextEpisode);
                }}
                aria-label="Next video"
                title="Next"
              >
                <IconNext size={19} />
              </button>

              <button
                className="player-icon-btn"
                onClick={() => seekBy(seekStepSec)}
                aria-label={`Forward ${seekStepSec} seconds`}
                title={`+${seekStepSec}s (L)`}
              >
                <IconForward10 size={20} seconds={seekStepSec} />
              </button>
            </div>

            <div className="transport-group">
              <button
                className="player-icon-btn"
                onClick={cycleAspect}
                aria-label="Cycle aspect ratio"
                title="Cycle Aspect Ratio"
              >
                <IconAspect size={18} />
              </button>
              <button
                className="player-icon-btn"
                onClick={toggleFullscreen}
                aria-label="Toggle fullscreen"
                title="Fullscreen (F)"
              >
                <IconFullscreen size={18} />
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Screen 4: Floating Speed Bar */}
      {activePanel === "speed" && (
        <div className="player-speed-floating" onClick={(e) => e.stopPropagation()}>
          <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
            <button
              className="player-icon-btn"
              style={{ border: "1px solid var(--player-hairline)", width: 36, height: 36 }}
              onClick={() => applySpeed(playbackRate - 0.1)}
              aria-label="Decrease speed"
            >
              −
            </button>
            <div style={{ textAlign: "center" }}>
              <div className="player-osd-value">{playbackRate.toFixed(2)}x</div>
              <div style={{ fontSize: 11, color: "#a1a1aa" }}>Playback Speed</div>
            </div>
            <div style={{ display: "flex", gap: 6 }}>
              <button
                className="player-icon-btn"
                style={{ border: "1px solid var(--player-hairline)", width: 36, height: 36 }}
                onClick={() => applySpeed(playbackRate + 0.1)}
                aria-label="Increase speed"
              >
                +
              </button>
              <button className="shortcut-pill" style={{ height: 36 }} onClick={() => applySpeed(1.0)}>
                Reset
              </button>
            </div>
          </div>

          <input
            type="range"
            min={0.25}
            max={4.0}
            step={0.05}
            value={playbackRate}
            onChange={(e) => applySpeed(Number(e.target.value))}
            style={{ width: "100%", accentColor: "#ffffff" }}
          />

          <div className="chip-wrap" style={{ justifyContent: "space-between" }}>
            {SPEED_PRESETS.map((preset) => (
              <button
                key={preset}
                className={Math.abs(playbackRate - preset) < 0.02 ? "shortcut-pill active" : "shortcut-pill"}
                style={{ height: 28, padding: "0 10px" }}
                onClick={() => applySpeed(preset)}
              >
                <span className="mono-time">{preset}x</span>
              </button>
            ))}
          </div>
        </div>
      )}

      {/* Screen 4: Adaptive Slide-In Side/Bottom Panel */}
      {activePanel && activePanel !== "speed" && (
        <>
          <div className="player-panel-backdrop" onClick={() => setActivePanel(null)} />
          <aside className="player-side-panel" onClick={(e) => e.stopPropagation()}>
            <div className="panel-head">
              <h2 className="panel-title">
                {activePanel === "subtitle"
                  ? "Subtitle Studio"
                  : activePanel === "audio"
                    ? "Audio & Stream Tools"
                    : activePanel === "aspect"
                      ? "Aspect Ratio"
                      : activePanel === "more"
                        ? "Player Options"
                        : "Sleep Timer"}
              </h2>
              <button
                className="player-icon-btn"
                style={{ width: 34, height: 34 }}
                onClick={() => setActivePanel(null)}
                aria-label="Close panel"
              >
                <IconClose size={16} />
              </button>
            </div>

            {activePanel === "more" && (
              <>
                <button className="panel-option" onClick={() => setActivePanel("subtitle")}>
                  <span>Subtitle &amp; Impor .srt / .vtt / .ass</span>
                  <IconSubtitles size={16} />
                </button>
                <button className="panel-option" onClick={() => setActivePanel("aspect")}>
                  <span>Aspect Ratio ({ASPECT_OPTIONS.find((o) => o.id === aspectMode)?.label})</span>
                  <IconAspect size={16} />
                </button>
                <button className="panel-option" onClick={() => setActivePanel("audio")}>
                  <span>Audio, Codec &amp; VLC (.m3u)</span>
                  <IconVolume size={16} />
                </button>
                <button className="panel-option" onClick={() => setActivePanel("sleep")}>
                  <span>Sleep Timer</span>
                  <IconTimer size={16} />
                </button>
                <button
                  className="panel-option"
                  onClick={async () => {
                    await api.resetMediaProgress(details.id).catch(() => {});
                    fallbackRestartFromZero("Progress reset to 0:00");
                    setActivePanel(null);
                  }}
                >
                  <span>Reset Posisi Video Ini (Mulai 0:00)</span>
                </button>

                <div
                  style={{
                    padding: 12,
                    borderRadius: 8,
                    background: "var(--player-panel-card)",
                    border: "1px solid var(--player-hairline)",
                    display: "flex",
                    flexDirection: "column",
                    gap: 4,
                    fontSize: 12,
                    color: "#d4d4d8",
                  }}
                >
                  <div style={{ color: "#a1a1aa", fontSize: 11, fontWeight: 600 }}>FILE DETAILS</div>
                  <div className="mono-time" style={{ wordBreak: "break-all" }}>
                    {details.fileName}
                  </div>
                  <div>
                    {containerLabel(details.fileName, details.mimeType)} · {formatBytes(details.fileSize)}
                  </div>
                  {codec?.videoCodec && <div>Video: {shortCodecName(codec.videoCodec)}</div>}
                  {codec?.audioCodec && (
                    <div>
                      Audio: {shortCodecName(codec.audioCodec)}
                      {codec.audioChannels > 0 ? ` (${codec.audioChannels}ch)` : ""}
                    </div>
                  )}
                </div>
              </>
            )}

            {activePanel === "subtitle" && (
              <>
                <button
                  className="shortcut-pill active"
                  style={{ width: "100%", justifyContent: "center", height: 38 }}
                  onClick={() => subFileInputRef.current?.click()}
                >
                  + Import Local Subtitle (.srt / .vtt / .ass)
                </button>

                <button
                  className={activeSubId === "" ? "panel-option active" : "panel-option"}
                  onClick={() => setActiveSubId("")}
                >
                  <span>Off</span>
                  {activeSubId === "" && <IconCheck size={16} />}
                </button>

                {localSubName && (
                  <button
                    className={activeSubId === "__local__" ? "panel-option active" : "panel-option"}
                    onClick={() => setActiveSubId("__local__")}
                  >
                    <div style={{ minWidth: 0 }}>
                      <div>{localSubName}</div>
                      <div style={{ fontSize: 11, opacity: 0.7 }}>Local UTF-8 Import</div>
                    </div>
                    {activeSubId === "__local__" && <IconCheck size={16} />}
                  </button>
                )}

                {subtitles.map((track) => (
                  <button
                    key={track.id}
                    className={activeSubId === track.id ? "panel-option active" : "panel-option"}
                    onClick={() => setActiveSubId(track.id)}
                  >
                    <div style={{ minWidth: 0 }}>
                      <div>{track.label}</div>
                      <div style={{ fontSize: 11, opacity: 0.7 }}>{track.source}</div>
                    </div>
                    {activeSubId === track.id && <IconCheck size={16} />}
                  </button>
                ))}

                {subLoading && (
                  <p style={{ margin: 0, fontSize: 12, color: "#a1a1aa" }}>Extracting subtitle...</p>
                )}

                {/* Timing Delay & Speed Sync */}
                <div
                  style={{
                    borderTop: "1px solid var(--player-hairline)",
                    paddingTop: 12,
                    display: "flex",
                    flexDirection: "column",
                    gap: 10,
                  }}
                >
                  <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                    <span className="modal-label" style={{ color: "#a1a1aa" }}>
                      Delay / Sync
                    </span>
                    <span className="mono-time" style={{ fontSize: 13 }}>
                      {subDelaySec >= 0 ? `+${subDelaySec.toFixed(1)}s` : `${subDelaySec.toFixed(1)}s`}
                    </span>
                  </div>
                  <div style={{ display: "flex", gap: 6 }}>
                    <button
                      className="shortcut-pill"
                      style={{ flex: 1, justifyContent: "center" }}
                      onClick={() => setSubDelaySec((d) => Math.round((d - 0.5) * 10) / 10)}
                    >
                      −0.5s
                    </button>
                    <button
                      className="shortcut-pill"
                      style={{ flex: 1, justifyContent: "center" }}
                      onClick={() => setSubDelaySec((d) => Math.round((d - 0.1) * 10) / 10)}
                    >
                      −0.1s
                    </button>
                    <button
                      className="shortcut-pill"
                      style={{ padding: "0 8px" }}
                      onClick={() => setSubDelaySec(0)}
                    >
                      0s
                    </button>
                    <button
                      className="shortcut-pill"
                      style={{ flex: 1, justifyContent: "center" }}
                      onClick={() => setSubDelaySec((d) => Math.round((d + 0.1) * 10) / 10)}
                    >
                      +0.1s
                    </button>
                    <button
                      className="shortcut-pill"
                      style={{ flex: 1, justifyContent: "center" }}
                      onClick={() => setSubDelaySec((d) => Math.round((d + 0.5) * 10) / 10)}
                    >
                      +0.5s
                    </button>
                  </div>

                  <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                    <span className="modal-label" style={{ color: "#a1a1aa" }}>
                      Subtitle Speed
                    </span>
                    <span className="mono-time" style={{ fontSize: 13 }}>
                      {subSpeed.toFixed(2)}x
                    </span>
                  </div>
                  <div style={{ display: "flex", gap: 6 }}>
                    <button
                      className="shortcut-pill"
                      style={{ flex: 1, justifyContent: "center" }}
                      onClick={() => setSubSpeed((s) => Math.max(0.85, Math.round((s - 0.01) * 100) / 100))}
                    >
                      −1%
                    </button>
                    <button
                      className="shortcut-pill"
                      style={{ flex: 1, justifyContent: "center" }}
                      onClick={() => setSubSpeed(1.0)}
                    >
                      1.00x
                    </button>
                    <button
                      className="shortcut-pill"
                      style={{ flex: 1, justifyContent: "center" }}
                      onClick={() => setSubSpeed((s) => Math.min(1.15, Math.round((s + 0.01) * 100) / 100))}
                    >
                      +1%
                    </button>
                  </div>
                </div>

                {/* Visual Appearance (Font Size, Vertical Position, Text/BG Colors, Opacity, Outline) */}
                <div
                  style={{
                    borderTop: "1px solid var(--player-hairline)",
                    paddingTop: 12,
                    display: "flex",
                    flexDirection: "column",
                    gap: 10,
                  }}
                >
                  <div style={{ display: "flex", justifyContent: "space-between" }}>
                    <span className="modal-label" style={{ color: "#a1a1aa" }}>
                      Font Size
                    </span>
                    <span className="mono-time" style={{ fontSize: 12 }}>
                      {subStyle.fontSizePx}px
                    </span>
                  </div>
                  <input
                    type="range"
                    min={14}
                    max={34}
                    step={1}
                    value={subStyle.fontSizePx}
                    onChange={(e) => updateSubStyle({ fontSizePx: Number(e.target.value) })}
                    style={{ width: "100%", accentColor: "#ffffff" }}
                  />

                  <div style={{ display: "flex", justifyContent: "space-between" }}>
                    <span className="modal-label" style={{ color: "#a1a1aa" }}>
                      Vertical Position (+Lift)
                    </span>
                    <span className="mono-time" style={{ fontSize: 12 }}>
                      +{subStyle.verticalOffsetPx}px
                    </span>
                  </div>
                  <input
                    type="range"
                    min={0}
                    max={160}
                    step={8}
                    value={subStyle.verticalOffsetPx}
                    onChange={(e) => updateSubStyle({ verticalOffsetPx: Number(e.target.value) })}
                    style={{ width: "100%", accentColor: "#ffffff" }}
                  />

                  <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                    <span className="modal-label" style={{ color: "#a1a1aa" }}>
                      Text Color
                    </span>
                    <div style={{ display: "flex", gap: 8 }}>
                      {TEXT_COLOR_SWATCHES.map((col) => (
                        <button
                          key={col}
                          type="button"
                          className={subStyle.textColor === col ? "color-swatch active" : "color-swatch"}
                          style={{ background: col }}
                          onClick={() => updateSubStyle({ textColor: col })}
                          aria-label={`Text color ${col}`}
                        />
                      ))}
                    </div>
                  </div>

                  <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                    <span className="modal-label" style={{ color: "#a1a1aa" }}>
                      Background
                    </span>
                    <div style={{ display: "flex", gap: 8 }}>
                      {BG_COLOR_SWATCHES.map((col) => (
                        <button
                          key={col}
                          type="button"
                          className={subStyle.bgColor === col ? "color-swatch active" : "color-swatch"}
                          style={{
                            background:
                              col === "transparent"
                                ? "repeating-linear-gradient(45deg,#333 0,#333 4px,#111 4px,#111 8px)"
                                : col,
                          }}
                          onClick={() => updateSubStyle({ bgColor: col })}
                          aria-label={`Background ${col}`}
                        />
                      ))}
                    </div>
                  </div>

                  <div style={{ display: "flex", justifyContent: "space-between" }}>
                    <span className="modal-label" style={{ color: "#a1a1aa" }}>
                      BG Opacity
                    </span>
                    <span className="mono-time" style={{ fontSize: 12 }}>
                      {Math.round(subStyle.bgOpacity * 100)}%
                    </span>
                  </div>
                  <input
                    type="range"
                    min={0}
                    max={1}
                    step={0.05}
                    value={subStyle.bgOpacity}
                    onChange={(e) => updateSubStyle({ bgOpacity: Number(e.target.value) })}
                    style={{ width: "100%", accentColor: "#ffffff" }}
                  />

                  <label
                    style={{
                      display: "flex",
                      alignItems: "center",
                      justifyContent: "space-between",
                      fontSize: 13,
                      color: "#d4d4d8",
                      cursor: "pointer",
                    }}
                  >
                    <span>Text Outline / Shadow</span>
                    <input
                      type="checkbox"
                      checked={subStyle.outline}
                      onChange={(e) => updateSubStyle({ outline: e.target.checked })}
                      style={{ accentColor: "#ffffff" }}
                    />
                  </label>

                  <button
                    className="shortcut-pill"
                    style={{ justifyContent: "center" }}
                    onClick={() => {
                      setSubDelaySec(0);
                      setSubSpeed(1.0);
                      updateSubStyle(DEFAULT_SUB_STYLE);
                    }}
                  >
                    Reset Subtitle Style
                  </button>
                </div>
              </>
            )}

            {activePanel === "audio" && (
              <>
                <div>
                  <div className="modal-label" style={{ marginBottom: 8, color: "#a1a1aa" }}>
                    Volume ({muted ? "Muted" : `${Math.round(volume * 100)}%`})
                  </div>
                  <input
                    type="range"
                    min={0}
                    max={1}
                    step={0.05}
                    value={muted ? 0 : volume}
                    onChange={(e) => applyVolume(Number(e.target.value))}
                    style={{ width: "100%", accentColor: "#ffffff" }}
                  />
                </div>

                {useCompanionAudio && (
                  <button
                    className="shortcut-pill"
                    style={{ justifyContent: "center", height: 38 }}
                    onClick={() => {
                      const video = videoRef.current;
                      if (video) {
                        loadCompanionAudioAt(video.currentTime, !video.paused, true);
                        showOsd("Audio re-synced");
                      }
                    }}
                  >
                    Re-Sync Audio Now
                  </button>
                )}

                <div
                  style={{
                    padding: 12,
                    borderRadius: 8,
                    background: "var(--player-panel-card)",
                    border: "1px solid var(--player-hairline)",
                    display: "flex",
                    flexDirection: "column",
                    gap: 6,
                    fontSize: 13,
                  }}
                >
                  <div style={{ color: "#a1a1aa", fontSize: 11, fontWeight: 600 }}>STREAM INFO</div>
                  <div>Container: {containerLabel(details.fileName, details.mimeType)}</div>
                  <div>Size: {formatBytes(details.fileSize)}</div>
                  {codec?.videoCodec && <div>Video: {shortCodecName(codec.videoCodec)}</div>}
                  {codec?.audioCodec && (
                    <div>
                      Audio: {shortCodecName(codec.audioCodec)}
                      {codec.audioChannels > 0 ? ` (${codec.audioChannels}ch)` : ""}
                    </div>
                  )}
                  {useCompanionAudio && (
                    <div style={{ color: "#34d399" }}>Live Audio Bridge (Stereo PCM) active</div>
                  )}
                </div>

                <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                  <a className="panel-option" href={api.playlistUrl(details.id)}>
                    <span>Open in VLC (.m3u)</span>
                    <IconExternal size={15} />
                  </a>
                  <a
                    className="panel-option"
                    href={api.streamUrl(details.id)}
                    download={details.fileName}
                  >
                    <span>Download Original File</span>
                    <IconDownload size={15} />
                  </a>
                </div>
              </>
            )}

            {activePanel === "aspect" && (
              <>
                {ASPECT_OPTIONS.map((opt) => (
                  <button
                    key={opt.id}
                    className={aspectMode === opt.id ? "panel-option active" : "panel-option"}
                    onClick={() => {
                      setAspectMode(opt.id);
                      showOsd(opt.label);
                    }}
                  >
                    <span>{opt.label}</span>
                    {aspectMode === opt.id && <IconCheck size={16} />}
                  </button>
                ))}
              </>
            )}

            {activePanel === "sleep" && (
              <>
                <div style={{ textAlign: "center", padding: "8px 0" }}>
                  <div className="mono-time" style={{ fontSize: 34, fontWeight: 600 }}>
                    {sleepRemainingSec !== null
                      ? formatTime(Math.max(0, sleepRemainingSec) * 1000)
                      : formattedSleepInput}
                  </div>
                  <div style={{ fontSize: 12, color: "#a1a1aa", marginTop: 4 }}>
                    {sleepRemainingSec !== null ? "Timer running" : "Enter HHMM duration"}
                  </div>
                </div>

                <div className="numpad-grid">
                  {["1", "2", "3", "4", "5", "6", "7", "8", "9", "Clear", "0", "⌫"].map((key) => (
                    <button
                      key={key}
                      className="numpad-key"
                      onClick={() => {
                        if (key === "Clear") setSleepDigits("");
                        else if (key === "⌫") setSleepDigits((d) => d.slice(0, -1));
                        else setSleepDigits((d) => (d + key).slice(-4));
                      }}
                    >
                      {key}
                    </button>
                  ))}
                </div>

                <label
                  style={{
                    display: "flex",
                    alignItems: "center",
                    gap: 8,
                    fontSize: 13,
                    color: "#d4d4d8",
                    cursor: "pointer",
                  }}
                >
                  <input
                    type="checkbox"
                    checked={sleepFinishVideo}
                    onChange={(e) => setSleepFinishVideo(e.target.checked)}
                    style={{ accentColor: "#ffffff" }}
                  />
                  Finish current video before pausing
                </label>

                <div style={{ display: "flex", gap: 8 }}>
                  <button
                    className="shortcut-pill"
                    style={{ flex: 1, justifyContent: "center", height: 40 }}
                    onClick={() => {
                      setSleepRemainingSec(null);
                      setSleepDigits("");
                    }}
                  >
                    Stop
                  </button>
                  <button
                    className="shortcut-pill active"
                    style={{ flex: 1, justifyContent: "center", height: 40 }}
                    onClick={startSleepTimer}
                  >
                    Start
                  </button>
                </div>
              </>
            )}
          </aside>
        </>
      )}
    </div>
  );
}
