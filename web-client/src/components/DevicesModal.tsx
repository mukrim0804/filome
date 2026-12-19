import { useEffect, useState } from "react";
import { api } from "../api";
import type { PairedDevice } from "../types";
import { IconClose } from "./Icons";

interface DevicesModalProps {
  currentDeviceId: string | null;
  onClose: () => void;
  onRevokedSelf: () => void;
}

export function DevicesModal({ currentDeviceId, onClose, onRevokedSelf }: DevicesModalProps) {
  const [devices, setDevices] = useState<PairedDevice[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    setLoading(true);
    setError(null);
    try {
      const data = await api.listClients();
      setDevices(data.clients);
    } catch {
      setError("Failed to load paired devices.");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void load();
  }, []);

  async function handleRevoke(id: string) {
    try {
      await api.revokeClient(id);
      if (id === currentDeviceId) {
        onRevokedSelf();
        return;
      }
      setDevices((prev) => prev.filter((d) => d.id !== id));
    } catch {
      setError("Could not revoke device.");
    }
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h2 className="modal-title">Paired Devices ({devices.length})</h2>
          <button className="btn-icon" onClick={onClose} aria-label="Close">
            <IconClose size={16} />
          </button>
        </div>

        {error && <div className="error-box">{error}</div>}

        {loading ? (
          <p className="section-meta">Loading connected devices...</p>
        ) : devices.length === 0 ? (
          <p className="section-meta">No paired devices recorded.</p>
        ) : (
          <div className="video-list">
            {devices.map((device) => {
              const isCurrent = device.id === currentDeviceId;
              return (
                <div
                  className="video-row"
                  key={device.id}
                  style={{ cursor: "default", padding: "10px 12px" }}
                >
                  <div className="video-row-main">
                    <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                      <span className="item-title" style={{ fontSize: 14 }}>
                        {device.deviceName}
                      </span>
                      {isCurrent && <span className="badge-pill badge-pill-accent">This browser</span>}
                    </div>
                    <span className="item-sub">
                      {device.deviceType.toUpperCase()} · Last active{" "}
                      {new Date(device.lastSeen).toLocaleString()}
                    </span>
                  </div>
                  <button
                    className="btn btn-danger"
                    style={{ height: 32, padding: "0 10px", fontSize: 13 }}
                    onClick={() => void handleRevoke(device.id)}
                  >
                    Revoke
                  </button>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
}
