export interface ServerCapabilities {
  directPlay: boolean;
  httpRange: boolean;
  subtitlesWebVtt: boolean;
  transcoding: boolean;
}

export interface ServerInfo {
  name: string;
  version: string;
  protocolVersion: number;
  deviceName: string;
  platform: string;
  authRequired: boolean;
  capabilities: ServerCapabilities;
}

export interface DeviceInfo {
  authenticated: boolean;
  authRequired: boolean;
  deviceId: string | null;
  deviceName: string | null;
  deviceType: string | null;
}

export interface PairedDevice {
  id: string;
  deviceName: string;
  deviceType: string;
  pairedAt: number;
  lastSeen: number;
}

export interface PairRequestCreated {
  requestId: string;
  claimSecret: string;
  qrPayload: string;
  qrSvgUrl: string;
  expiresAtMs: number;
}

export interface ClaimPairStatus {
  status: "pending" | "approved";
  device?: PairedDevice | null;
}

export interface MediaCodecInfo {
  videoCodec: string | null;
  audioCodec: string | null;
  audioChannels: number;
  browserVideoLikelySupported: boolean;
  browserAudioLikelySupported: boolean;
  embeddedSubtitleCount: number;
  note: string | null;
}

export interface MediaItem {
  id: string;
  title: string;
  fileName: string;
  fileSize: number;
  mimeType: string;
  lastModifiedMs: number;
  durationMs: number;
  seriesName: string | null;
  codecInfo?: MediaCodecInfo | null;
  sortOrder?: number;
}

export interface SeriesGroup {
  name: string;
  episodeCount: number;
  episodes: MediaItem[];
}

export interface MediaCatalog {
  items: MediaItem[];
  total: number;
  series: SeriesGroup[];
  movies: MediaItem[];
  folders?: string[];
}

export interface SubtitleTrack {
  id: string;
  label: string;
  language: string;
  format: string;
  source: string;
  url: string;
}

export interface WatchProgress {
  mediaId: string;
  positionMs: number;
  durationMs: number;
  completed: boolean;
  updatedAt: number;
  applied?: boolean;
}

export interface PlaybackSession {
  id: string;
  mediaId: string;
  deviceId: string;
  positionMs: number;
  status: string;
  startedAt: number;
  updatedAt: number;
}
