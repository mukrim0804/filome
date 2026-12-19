export interface VttCue {
  startSec: number;
  endSec: number;
  text: string;
}

const TIMESTAMP_RE =
  /^(?:(\d{1,2}):)?(\d{2}):(\d{2})[.,](\d{1,3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})[.,](\d{1,3})/;

const ASS_TIME_RE = /^(\d{1,2}):(\d{2}):(\d{2})\.(\d{1,2})$/;

function toSeconds(h: string | undefined, m: string, s: string, ms: string): number {
  const hours = h ? Number(h) : 0;
  const mins = Number(m);
  const secs = Number(s);
  const millis = Number(ms.padEnd(3, "0").slice(0, 3));
  return hours * 3600 + mins * 60 + secs + millis / 1000;
}

function parseAssSeconds(raw: string): number | null {
  const m = ASS_TIME_RE.exec(raw.trim());
  if (!m) return null;
  return Number(m[1]) * 3600 + Number(m[2]) * 60 + Number(m[3]) + Number(m[4].padEnd(2, "0")) / 100;
}

function cleanCueLine(raw: string): string {
  return raw
    .replace(/\{[^}]*\}/g, "")
    .replace(/<[^>]+>/g, "")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .trim();
}

export function parseWebVtt(rawVtt: string): VttCue[] {
  const lines = rawVtt.replace(/\uFEFF/g, "").replace(/\r\n?/g, "\n").split("\n");
  const cues: VttCue[] = [];

  let i = 0;
  while (i < lines.length) {
    const line = lines[i].trim();
    const match = TIMESTAMP_RE.exec(line);
    if (!match) {
      i++;
      continue;
    }

    const startSec = toSeconds(match[1], match[2], match[3], match[4]);
    const endSec = toSeconds(match[5], match[6], match[7], match[8]);
    i++;

    const textLines: string[] = [];
    while (i < lines.length && lines[i].trim() !== "") {
      const cleaned = cleanCueLine(lines[i]);
      if (cleaned) textLines.push(cleaned);
      i++;
    }

    if (textLines.length > 0 && endSec > startSec) {
      cues.push({ startSec, endSec, text: textLines.join("\n") });
    }
  }

  return cues;
}

export function parseAssSubtitles(rawAss: string): VttCue[] {
  const lines = rawAss.replace(/\uFEFF/g, "").replace(/\r\n?/g, "\n").split("\n");
  const cues: VttCue[] = [];
  let inEvents = false;
  let startCol = 1;
  let endCol = 2;
  let textCol = 9;

  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (line.startsWith("[")) {
      inEvents = line.toLowerCase() === "[events]";
      continue;
    }
    if (!inEvents) continue;

    if (line.toLowerCase().startsWith("format:")) {
      const cols = line
        .slice(7)
        .split(",")
        .map((c) => c.trim().toLowerCase());
      const s = cols.indexOf("start");
      const e = cols.indexOf("end");
      const t = cols.indexOf("text");
      if (s >= 0) startCol = s;
      if (e >= 0) endCol = e;
      if (t >= 0) textCol = t;
      continue;
    }

    if (line.toLowerCase().startsWith("dialogue:")) {
      const payload = line.slice(9).trimStart();
      const parts = payload.split(",");
      if (parts.length <= Math.max(startCol, endCol, textCol)) continue;
      const startSec = parseAssSeconds(parts[startCol]);
      const endSec = parseAssSeconds(parts[endCol]);
      if (startSec === null || endSec === null || endSec <= startSec) continue;
      const joinedText = parts
        .slice(textCol)
        .join(",")
        .replace(/\\N/g, "\n")
        .replace(/\\n/g, "\n")
        .replace(/\\h/g, " ");
      const cleaned = joinedText
        .split("\n")
        .map(cleanCueLine)
        .filter(Boolean)
        .join("\n");
      if (cleaned) cues.push({ startSec, endSec, text: cleaned });
    }
  }

  return cues;
}

/**
 * Universal client-side subtitle parser supporting .srt, .vtt, and .ass/.ssa (UTF-8).
 */
export function parseSubtitleFile(rawText: string, fileName = ""): VttCue[] {
  const lower = fileName.toLowerCase();
  if (lower.endsWith(".ass") || lower.endsWith(".ssa") || rawText.includes("[Events]")) {
    return parseAssSubtitles(rawText);
  }
  return parseWebVtt(rawText);
}

/**
 * Returns active cues adjusted for user timing delay (seconds) and subtitle speed multiplier.
 * Positive delaySec shifts subtitles later; negative shifts earlier.
 */
export function getActiveCueTexts(
  cues: VttCue[],
  currentTimeSec: number,
  delaySec = 0,
  speedFactor = 1,
): string[] {
  if (cues.length === 0) return [];
  const effectiveTime = currentTimeSec * speedFactor - delaySec;
  const active: string[] = [];
  for (let i = 0; i < cues.length; i++) {
    const cue = cues[i];
    if (effectiveTime >= cue.startSec && effectiveTime <= cue.endSec) {
      active.push(cue.text);
    }
  }
  return active;
}
