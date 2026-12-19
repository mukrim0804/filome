import { useState } from "react";
import { api } from "../api";
import { IconCheck, IconPlay } from "./Icons";

interface MediaThumbnailProps {
  mediaId: string;
  alt: string;
  durationText?: string;
  hasSubtitles?: boolean;
  progressPct?: number;
  completed?: boolean;
  isNew?: boolean;
  listMode?: boolean;
  selectable?: boolean;
  selected?: boolean;
}

export function MediaThumbnail({
  mediaId,
  alt,
  durationText,
  hasSubtitles = false,
  progressPct = 0,
  completed = false,
  isNew = false,
  listMode = false,
  selectable = false,
  selected = false,
}: MediaThumbnailProps) {
  const [failed, setFailed] = useState(false);
  const [loaded, setLoaded] = useState(false);

  return (
    <div className={listMode ? "thumb-frame thumb-list" : "thumb-frame"}>
      {!failed ? (
        <img
          src={api.thumbnailUrl(mediaId)}
          alt={alt}
          loading="lazy"
          className={loaded ? "thumb-img loaded" : "thumb-img"}
          onLoad={() => setLoaded(true)}
          onError={() => setFailed(true)}
        />
      ) : (
        <div className="thumb-fallback" aria-hidden="true">
          <IconPlay size={listMode ? 18 : 26} />
        </div>
      )}

      <div className="thumb-top-left">
        {completed ? (
          <span className="thumb-badge-done">WATCHED</span>
        ) : isNew ? (
          <span className="thumb-badge-new">NEW</span>
        ) : null}
      </div>

      {selectable && (
        <div className="thumb-top-right">
          <span className={selected ? "thumb-check selected" : "thumb-check"}>
            {selected && <IconCheck size={13} />}
          </span>
        </div>
      )}

      {(hasSubtitles || durationText) && (
        <div className="thumb-bottom-right">
          {hasSubtitles && <span className="thumb-pill-dark mono-time">CC</span>}
          {durationText && <span className="thumb-pill-dark mono-time">{durationText}</span>}
        </div>
      )}

      {progressPct > 0 && !completed && (
        <div className="thumb-progress">
          <div className="thumb-progress-fill" style={{ width: `${progressPct}%` }} />
        </div>
      )}
    </div>
  );
}
