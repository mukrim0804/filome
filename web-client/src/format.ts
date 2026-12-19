export function formatBytes(bytes: number): string {
  if (bytes <= 0) return "0 B";
  const units = ["B", "KB", "MB", "GB", "TB"];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit++;
  }
  return `${value >= 10 || unit === 0 ? value.toFixed(0) : value.toFixed(1)} ${units[unit]}`;
}

export function formatTime(ms: number): string {
  if (!Number.isFinite(ms) || ms <= 0) return "0:00";
  const totalSeconds = Math.floor(ms / 1000);
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  const pad = (n: number) => String(n).padStart(2, "0");
  return hours > 0 ? `${hours}:${pad(minutes)}:${pad(seconds)}` : `${minutes}:${pad(seconds)}`;
}

export function formatRemaining(positionMs: number, durationMs: number): string {
  if (durationMs <= 0) return "";
  const remainMin = Math.max(1, Math.ceil((durationMs - positionMs) / 60_000));
  return `${remainMin}m left`;
}

export function progressPercent(positionMs: number, durationMs: number): number {
  if (durationMs <= 0 || positionMs <= 0) return 0;
  return Math.min(100, Math.round((positionMs / durationMs) * 100));
}

export function containerLabel(fileName: string, mimeType: string): string {
  const ext = fileName.split(".").pop()?.toUpperCase();
  if (ext && ext.length <= 4) return ext;
  if (mimeType.includes("matroska")) return "MKV";
  if (mimeType.includes("mp4")) return "MP4";
  if (mimeType.includes("webm")) return "WEBM";
  return "MEDIA";
}

export function shortCodecName(mime: string | null | undefined): string {
  if (!mime) return "Unknown";
  const m = mime.toLowerCase();
  if (m.includes("hevc") || m.includes("h265")) return "HEVC";
  if (m.includes("avc") || m.includes("h264")) return "H.264";
  if (m.includes("vp9")) return "VP9";
  if (m.includes("av01")) return "AV1";
  if (m.includes("eac3")) return "E-AC-3";
  if (m.includes("ac3")) return "AC-3";
  if (m.includes("dts")) return "DTS";
  if (m.includes("mp4a") || m.includes("aac")) return "AAC";
  if (m.includes("opus")) return "Opus";
  if (m.includes("flac")) return "FLAC";
  if (m.includes("mpeg")) return "MP3";
  return mime.replace(/^(video|audio)\//, "").toUpperCase();
}
