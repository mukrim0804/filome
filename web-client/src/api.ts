import type {
  ClaimPairStatus,
  DeviceInfo,
  MediaCatalog,
  MediaItem,
  PairedDevice,
  PairRequestCreated,
  PlaybackSession,
  ServerInfo,
  SubtitleTrack,
  WatchProgress,
} from "./types";

export class ApiError extends Error {
  status: number;
  code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

async function requestJson<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    ...init,
    credentials: "same-origin",
    headers: {
      ...(init?.body ? { "Content-Type": "application/json" } : {}),
      ...(init?.headers ?? {}),
    },
  });

  if (!res.ok) {
    let code = "request_failed";
    let message = `HTTP ${res.status}`;
    try {
      const err = (await res.json()) as { error?: string; message?: string };
      if (err.error) code = err.error;
      if (err.message) message = err.message;
    } catch {
      // Ignore non-JSON error bodies
    }
    throw new ApiError(res.status, code, message);
  }

  return (await res.json()) as T;
}

export function detectDefaultDeviceName(): string {
  const ua = navigator.userAgent;
  const browser = ua.includes("Edg/")
    ? "Edge"
    : ua.includes("Firefox/")
      ? "Firefox"
      : ua.includes("Chrome/")
        ? "Chrome"
        : ua.includes("Safari/")
          ? "Safari"
          : "Browser";
  const os = ua.includes("Windows")
    ? "Windows"
    : ua.includes("Mac OS")
      ? "Mac"
      : ua.includes("Android")
        ? "Android"
        : ua.includes("iPhone") || ua.includes("iPad")
          ? "iOS"
          : ua.includes("Linux")
            ? "Linux"
            : "Device";
  return `${os} ${browser}`;
}

export function isFirefoxBrowser(): boolean {
  return navigator.userAgent.includes("Firefox/");
}

export const api = {
  getServerInfo: () => requestJson<ServerInfo>("/api/server/info"),
  getDeviceInfo: () => requestJson<DeviceInfo>("/api/device/info"),

  pairDevice: (pairingToken: string, deviceName: string, deviceType = "web") =>
    requestJson<PairedDevice>("/api/device/pair", {
      method: "POST",
      body: JSON.stringify({ pairingToken, deviceName, deviceType }),
    }),

  createPairRequest: (deviceName: string, deviceType = "web") =>
    requestJson<PairRequestCreated>("/api/device/pair-request", {
      method: "POST",
      body: JSON.stringify({ deviceName, deviceType }),
    }),

  claimPairRequest: (requestId: string, claimSecret: string) =>
    requestJson<ClaimPairStatus>(
      `/api/device/pair-request/${encodeURIComponent(requestId)}/claim`,
      {
        method: "POST",
        body: JSON.stringify({ claimSecret }),
      },
    ),

  listClients: () =>
    requestJson<{ clients: PairedDevice[]; total: number }>("/api/device/clients"),

  revokeClient: (deviceId: string) =>
    requestJson<{ status: string }>(`/api/device/clients/${encodeURIComponent(deviceId)}`, {
      method: "DELETE",
    }),

  getMediaCatalog: (signal?: AbortSignal) => requestJson<MediaCatalog>("/api/media", { signal }),
  getMediaDetails: (mediaId: string, signal?: AbortSignal) =>
    requestJson<MediaItem>(`/api/media/${encodeURIComponent(mediaId)}`, { signal }),

  updateMedia: (
    mediaId: string,
    payload: {
      title?: string;
      seriesName?: string;
      clearSeries?: boolean;
      sortOrder?: number;
    },
  ) =>
    requestJson<MediaItem>(`/api/media/${encodeURIComponent(mediaId)}`, {
      method: "PUT",
      body: JSON.stringify(payload),
    }),

  deleteMedia: (mediaId: string) =>
    requestJson<{ id: string; deleted: boolean }>(`/api/media/${encodeURIComponent(mediaId)}`, {
      method: "DELETE",
    }),

  createFolder: (path: string) =>
    requestJson<{ folderName: string; affectedCount: number }>("/api/media/folders", {
      method: "POST",
      body: JSON.stringify({ path }),
    }),

  renameFolder: (oldName: string | null, newName: string, isMoviesBucket = false) =>
    requestJson<{ folderName: string; affectedCount: number }>("/api/media/folders", {
      method: "PUT",
      body: JSON.stringify({
        oldName: oldName ?? undefined,
        newName,
        isMoviesBucket,
      }),
    }),

  deleteFolder: (folderName: string | null, isMoviesBucket = false) => {
    const query = isMoviesBucket
      ? "movies=true"
      : `name=${encodeURIComponent(folderName ?? "")}`;
    return requestJson<{ folderName: string; affectedCount: number }>(
      `/api/media/folders?${query}`,
      { method: "DELETE" },
    );
  },

  getSubtitles: (mediaId: string, signal?: AbortSignal) =>
    requestJson<{ mediaId: string; tracks: SubtitleTrack[] }>(
      `/api/media/${encodeURIComponent(mediaId)}/subtitles`,
      { signal },
    ),

  listProgress: () =>
    requestJson<{ items: WatchProgress[]; total: number }>("/api/playback/progress"),

  resetAllHistory: () =>
    requestJson<{ clearedCount: number }>("/api/playback/progress", {
      method: "DELETE",
    }),

  resetMediaProgress: (mediaId: string) =>
    requestJson<{ clearedCount: number }>(`/api/playback/progress/${encodeURIComponent(mediaId)}`, {
      method: "DELETE",
    }),

  getProgress: (mediaId: string, signal?: AbortSignal) =>
    requestJson<WatchProgress>(`/api/playback/progress/${encodeURIComponent(mediaId)}`, { signal }),

  updateProgress: (
    mediaId: string,
    payload: {
      positionMs: number;
      durationMs: number;
      updatedAt?: number;
      sessionId?: string;
      status?: "playing" | "paused";
    },
    keepalive = false,
  ) =>
    requestJson<WatchProgress>(`/api/playback/progress/${encodeURIComponent(mediaId)}`, {
      method: "PUT",
      keepalive,
      body: JSON.stringify(payload),
    }),

  startSession: (mediaId: string, positionMs: number, signal?: AbortSignal) =>
    requestJson<PlaybackSession>("/api/playback/session", {
      method: "POST",
      signal,
      body: JSON.stringify({ mediaId, positionMs }),
    }),

  closeSession: (
    sessionId: string,
    payload: { positionMs?: number; durationMs?: number; updatedAt?: number },
    keepalive = false,
  ) =>
    requestJson<PlaybackSession>(`/api/playback/session/${encodeURIComponent(sessionId)}/close`, {
      method: "POST",
      keepalive,
      body: JSON.stringify(payload),
    }),

  streamUrl: (mediaId: string) => `/api/media/${encodeURIComponent(mediaId)}/stream`,
  thumbnailUrl: (mediaId: string) => `/api/media/${encodeURIComponent(mediaId)}/thumbnail`,
  audioWavUrl: (mediaId: string, startMs: number) =>
    `/api/media/${encodeURIComponent(mediaId)}/audio.wav?startMs=${Math.max(0, Math.floor(startMs))}`,
  playlistUrl: (mediaId: string) => `/api/media/${encodeURIComponent(mediaId)}/playlist.m3u`,
};
