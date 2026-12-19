import { FormEvent, useCallback, useEffect, useState } from "react";
import { api, ApiError, detectDefaultDeviceName } from "../api";
import type { PairRequestCreated, ServerInfo } from "../types";
import { FilomeBrand } from "./FilomeBrand";

interface PairingViewProps {
  serverInfo: ServerInfo | null;
  theme: "light" | "dark";
  initialError?: string | null;
  onPaired: () => void;
}

export function PairingView({ serverInfo, theme, initialError, onPaired }: PairingViewProps) {
  const [pin, setPin] = useState("");
  const [deviceName, setDeviceName] = useState(() => detectDefaultDeviceName());
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(initialError ?? null);

  const [qrRequest, setQrRequest] = useState<PairRequestCreated | null>(null);
  const [qrStatus, setQrStatus] = useState<"loading" | "waiting" | "expired">("loading");

  const startReverseQr = useCallback(async () => {
    setQrStatus("loading");
    try {
      const created = await api.createPairRequest(
        deviceName.trim() || detectDefaultDeviceName(),
        "web",
      );
      setQrRequest(created);
      setQrStatus("waiting");
    } catch {
      setQrStatus("expired");
    }
  }, [deviceName]);

  useEffect(() => {
    void startReverseQr();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (!qrRequest || qrStatus !== "waiting") return;
    let active = true;

    const timer = window.setInterval(async () => {
      if (!active) return;
      try {
        const res = await api.claimPairRequest(qrRequest.requestId, qrRequest.claimSecret);
        if (!active) return;
        if (res.status === "approved") {
          window.clearInterval(timer);
          onPaired();
        }
      } catch (err) {
        if (!active) return;
        if (err instanceof ApiError && err.status === 401) {
          setQrStatus("expired");
          window.clearInterval(timer);
        }
      }
    }, 1500);

    return () => {
      active = false;
      window.clearInterval(timer);
    };
  }, [onPaired, qrRequest, qrStatus]);

  async function handleSubmitPin(e: FormEvent) {
    e.preventDefault();
    const digits = pin.replace(/\D/g, "");
    if (digits.length !== 6) {
      setError("Enter the 6-digit PIN displayed in the FILOME app on your phone.");
      return;
    }

    setSubmitting(true);
    setError(null);
    try {
      await api.pairDevice(digits, deviceName.trim() || detectDefaultDeviceName(), "web");
      onPaired();
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
      } else {
        setError("Could not connect to FILOME host.");
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="pair-center">
      <div className="pair-card">
        <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
          <FilomeBrand variant="horizontal" theme={theme} height={36} />
          {serverInfo && <span className="badge-pill">{serverInfo.deviceName}</span>}
        </div>

        <div className="pair-split">
          <div className="pair-pane">
            <h1 className="modal-title" style={{ fontSize: 18 }}>
              Scan from your phone
            </h1>
            <p className="section-meta" style={{ margin: 0 }}>
              Open FILOME on Android, go to <strong>Server</strong>, and tap{" "}
              <strong>Scan QR from Laptop</strong> (or <strong>Approve</strong>).
            </p>

            <div className="qr-frame">
              {qrStatus === "waiting" && qrRequest ? (
                <img
                  src={qrRequest.qrSvgUrl}
                  alt="Scan this QR code from FILOME Android app"
                  className="qr-img"
                />
              ) : qrStatus === "loading" ? (
                <span className="section-meta">Generating QR...</span>
              ) : (
                <div style={{ textAlign: "center", padding: 12 }}>
                  <p className="section-meta" style={{ marginBottom: 10 }}>
                    QR expired
                  </p>
                  <button className="btn" type="button" onClick={() => void startReverseQr()}>
                    Refresh QR
                  </button>
                </div>
              )}
            </div>

            {qrStatus === "waiting" && (
              <span className="section-meta">Waiting for phone scan or approval...</span>
            )}
          </div>

          <form className="pair-pane pair-pane-divider" onSubmit={handleSubmitPin}>
            <h2 className="modal-title" style={{ fontSize: 18 }}>
              Or enter 6-digit PIN
            </h2>
            <p className="section-meta" style={{ margin: 0 }}>
              Type the 6-digit PIN shown on your Android screen.
            </p>

            {error && <div className="error-box">{error}</div>}

            <div className="field">
              <label htmlFor="pairing-pin">6-digit PIN</label>
              <input
                id="pairing-pin"
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                maxLength={7}
                placeholder="482 915"
                value={pin}
                onChange={(e) => setPin(e.target.value.replace(/[^\d\s-]/g, "").slice(0, 7))}
                className="mono-time"
                style={{
                  fontSize: "1.25rem",
                  letterSpacing: "0.22em",
                  textAlign: "center",
                  height: 44,
                }}
              />
            </div>

            <div className="field">
              <label htmlFor="device-name">Device name</label>
              <input
                id="device-name"
                type="text"
                maxLength={64}
                value={deviceName}
                onChange={(e) => setDeviceName(e.target.value)}
              />
            </div>

            <button className="btn btn-primary" type="submit" disabled={submitting} style={{ height: 40 }}>
              {submitting ? "Connecting..." : "Connect with PIN"}
            </button>
          </form>
        </div>
      </div>
    </div>
  );
}
