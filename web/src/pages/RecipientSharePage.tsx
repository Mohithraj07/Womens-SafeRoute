import { useEffect, useRef, useState } from 'react';
import { useParams } from 'react-router-dom';
import axios from 'axios';
import { Shield, KeyRound, MapPin, AlertTriangle, Radio, RefreshCw } from 'lucide-react';
import { extractApiError } from '../services/api';
import {
  requestRecipientChallenge,
  activateRecipientSession,
  fetchRecipientJourney,
  requestRecipientWsTicket,
  buildRecipientWebSocketUrl,
  RecipientJourneyViewDto,
} from '../services/journeysApi';
import { SafeRouteMap } from '../components/SafeRouteMap';

type WsConnectionState = 'DISCONNECTED' | 'CONNECTING' | 'LIVE' | 'RECONNECTING' | 'REVOKED';

export interface WsLocationEnvelope {
  type: 'LOCATION_UPDATE' | 'HEARTBEAT' | 'ACCESS_REVOKED' | 'JOURNEY_ENDED';
  journeyId?: string;
  shareId?: string;
  timestamp?: string;
  payload?: {
    latitude?: number;
    longitude?: number;
    accuracyMeters?: number;
  };
}

export function applyRecipientWsMessage(
  prev: RecipientJourneyViewDto | null,
  msg: WsLocationEnvelope,
): RecipientJourneyViewDto | null {
  if (!prev) return prev;
  if (msg.type === 'LOCATION_UPDATE' && msg.payload?.latitude != null && msg.payload?.longitude != null) {
    return {
      ...prev,
      latestLatitude: msg.payload.latitude,
      latestLongitude: msg.payload.longitude,
      accuracyMeters: msg.payload.accuracyMeters ?? prev.accuracyMeters,
      lastUpdatedAt: msg.timestamp ?? new Date().toISOString(),
    };
  }
  if (msg.type === 'JOURNEY_ENDED') {
    return { ...prev, status: 'COMPLETED' };
  }
  return prev;
}

export function RecipientSharePage() {
  const { token: urlToken } = useParams<{ token: string }>();
  const [activationToken, setActivationToken] = useState(urlToken || '');
  const [otp, setOtp] = useState('');
  const [devOtp, setDevOtp] = useState<string | null>(null);
  const [challengeRequested, setChallengeRequested] = useState(false);
  const [recipientJwt, setRecipientJwt] = useState<string | null>(null);
  const [view, setView] = useState<RecipientJourneyViewDto | null>(null);
  const [wsState, setWsState] = useState<WsConnectionState>('DISCONNECTED');
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [resendCooldown, setResendCooldown] = useState(0);
  const [reconnectTrigger, setReconnectTrigger] = useState(0);

  const wsRef = useRef<WebSocket | null>(null);
  const reconnectTimerRef = useRef<number | null>(null);
  const retryCountRef = useRef(0);

  useEffect(() => {
    if (resendCooldown <= 0) return;
    const timer = window.setInterval(() => {
      setResendCooldown((prev) => (prev <= 1 ? 0 : prev - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [resendCooldown]);

  useEffect(() => {
    if (!recipientJwt) return;

    let cancelled = false;

    const cleanupSocket = () => {
      if (reconnectTimerRef.current !== null) {
        window.clearTimeout(reconnectTimerRef.current);
        reconnectTimerRef.current = null;
      }
      if (wsRef.current) {
        wsRef.current.close();
        wsRef.current = null;
      }
    };

    const connectWebSocket = async () => {
      if (cancelled) return;
      setWsState(retryCountRef.current > 0 ? 'RECONNECTING' : 'CONNECTING');
      try {
        const { ticket } = await requestRecipientWsTicket(recipientJwt);
        if (cancelled) return;

        // Pass single-use ticket via Sec-WebSocket-Protocol subprotocol (never in URL)
        const socket = new WebSocket(buildRecipientWebSocketUrl(), ['saferoute.v1', `ticket.${ticket}`]);
        wsRef.current = socket;

        socket.onopen = () => {
          if (cancelled) {
            socket.close();
            return;
          }
          retryCountRef.current = 0;
          setWsState('LIVE');
        };

        socket.onmessage = (event) => {
          try {
            const msg = JSON.parse(String(event.data)) as WsLocationEnvelope;
            if (msg.type === 'ACCESS_REVOKED') {
              setWsState('REVOKED');
              setError('Location sharing access was revoked.');
              setRecipientJwt(null);
              setView(null);
              socket.close();
              return;
            }
            setView((prev) => applyRecipientWsMessage(prev, msg));
          } catch {
            // Ignore malformed frame
          }
        };

        socket.onclose = (event) => {
          if (cancelled) return;
          if (event.code === 4403) {
            setWsState('REVOKED');
            setError('Recipient access expired or revoked.');
            setRecipientJwt(null);
            setView(null);
            return;
          }
          // Controlled REST fallback + bounded exponential backoff reconnect
          void fetchRecipientJourney(recipientJwt)
            .then((latest) => {
              if (!cancelled) setView(latest);
            })
            .catch((err: unknown) => {
              if (cancelled) return;
              const status = axios.isAxiosError(err) ? err.response?.status : undefined;
              if (status === 401 || status === 403) {
                setWsState('REVOKED');
                setError('Recipient access expired or revoked.');
                setRecipientJwt(null);
                setView(null);
              }
            });

          if (retryCountRef.current < 5) {
            const delayMs = Math.min(16000, 1000 * Math.pow(2, retryCountRef.current));
            retryCountRef.current += 1;
            setWsState('RECONNECTING');
            reconnectTimerRef.current = window.setTimeout(() => {
              void connectWebSocket();
            }, delayMs);
          } else {
            setWsState('DISCONNECTED');
          }
        };
      } catch {
        if (!cancelled) {
          setWsState('DISCONNECTED');
        }
      }
    };

    void connectWebSocket();
    return () => {
      cancelled = true;
      cleanupSocket();
    };
  }, [recipientJwt, reconnectTrigger]);

  const handleRequestOtp = async (resend = false) => {
    setError(null);
    setLoading(true);
    try {
      const res = await requestRecipientChallenge(activationToken.trim(), resend);
      setChallengeRequested(true);
      setDevOtp(res.devOtp ?? null);
      setResendCooldown(60);
    } catch (err: unknown) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  };

  const handleActivate = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      const auth = await activateRecipientSession(activationToken.trim(), otp.trim());
      const journey = await fetchRecipientJourney(auth.recipientAccessToken);
      setView(journey);
      setRecipientJwt(auth.recipientAccessToken);
    } catch (err: unknown) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  };

  const handleRefreshFallback = async () => {
    if (!recipientJwt) return;
    setError(null);
    try {
      const journey = await fetchRecipientJourney(recipientJwt);
      setView(journey);
    } catch (err: unknown) {
      const status = axios.isAxiosError(err) ? err.response?.status : undefined;
      if (status === 401 || status === 403) {
        setWsState('REVOKED');
        setError('Recipient access expired or revoked.');
        setRecipientJwt(null);
        setView(null);
      } else {
        setError(extractApiError(err));
      }
    }
  };

  return (
    <div className="min-h-screen bg-slate-50 py-10 px-4">
      <div className="max-w-2xl mx-auto bg-white rounded-2xl border border-slate-200 p-6 space-y-5 shadow-sm">
        <div className="flex items-center gap-3">
          <Shield className="h-7 w-7 text-indigo-600" />
          <div>
            <h1 className="text-xl font-bold text-slate-900">Emergency Recipient Live Location</h1>
            <p className="text-xs text-slate-600">
              Restricted single-journey view. Requires verified-phone OTP activation.
            </p>
          </div>
        </div>

        {error && <div className="rounded-xl bg-rose-50 border border-rose-200 px-4 py-3 text-sm text-rose-800">{error}</div>}

        {!recipientJwt ? (
          <div className="space-y-4">
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">Activation Token</label>
              <input
                value={activationToken}
                onChange={(e) => setActivationToken(e.target.value)}
                placeholder="Paste activation token"
                className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
              />
            </div>

            <div className="flex gap-2">
              <button
                type="button"
                disabled={loading || !activationToken.trim()}
                onClick={() => void handleRequestOtp(false)}
                className="rounded-xl bg-indigo-600 text-white px-4 py-2 text-sm font-medium disabled:opacity-50 cursor-pointer"
              >
                Send Verification OTP
              </button>
              {challengeRequested && (
                <button
                  type="button"
                  disabled={loading || resendCooldown > 0}
                  onClick={() => void handleRequestOtp(true)}
                  className="rounded-xl border border-slate-300 px-4 py-2 text-sm font-medium text-slate-700 disabled:opacity-50 cursor-pointer"
                >
                  {resendCooldown > 0 ? `Resend OTP (${resendCooldown}s)` : 'Resend OTP'}
                </button>
              )}
            </div>

            {devOtp && (
              <div className="rounded-lg bg-amber-50 border border-amber-200 px-3 py-2 text-xs text-amber-900">
                Development OTP (testing only): <strong>{devOtp}</strong>
              </div>
            )}

            {challengeRequested && (
              <form onSubmit={(e) => void handleActivate(e)} className="space-y-3 pt-2 border-t border-slate-200">
                <label className="block text-xs font-medium text-slate-700">6-Digit Verification OTP</label>
                <input
                  value={otp}
                  onChange={(e) => setOtp(e.target.value)}
                  maxLength={6}
                  placeholder="Enter 6-digit OTP"
                  className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                />
                <button
                  type="submit"
                  disabled={loading || otp.trim().length !== 6}
                  className="inline-flex items-center gap-1.5 rounded-xl bg-emerald-600 text-white px-4 py-2 text-sm font-medium disabled:opacity-50 cursor-pointer"
                >
                  <KeyRound className="h-4 w-4" /> Activate Restricted Session
                </button>
              </form>
            )}
          </div>
        ) : (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-3">
                <span className="text-sm font-semibold text-slate-900">
                  Journey Status: <span className="text-indigo-700">{view?.status}</span>
                </span>
                <span
                  className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-xs font-medium ${
                    wsState === 'LIVE'
                      ? 'bg-emerald-100 text-emerald-800'
                      : wsState === 'RECONNECTING' || wsState === 'CONNECTING'
                        ? 'bg-amber-100 text-amber-800'
                        : 'bg-slate-100 text-slate-700'
                  }`}
                >
                  <Radio className="h-3 w-3" />
                  {wsState === 'LIVE' ? 'LIVE STREAM' : wsState}
                </span>
              </div>
              <div className="flex items-center gap-2">
                {wsState === 'DISCONNECTED' && (
                  <button
                    type="button"
                    onClick={() => {
                      retryCountRef.current = 0;
                      setReconnectTrigger((v) => v + 1);
                    }}
                    className="inline-flex items-center gap-1 rounded-lg bg-indigo-600 text-white px-3 py-1.5 text-xs font-medium cursor-pointer"
                  >
                    <RefreshCw className="h-3.5 w-3.5" /> Reconnect
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => void handleRefreshFallback()}
                  className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium cursor-pointer"
                >
                  Fallback Refresh
                </button>
              </div>
            </div>

            {(view?.originLabel || view?.destinationLabel) && (
              <div className="rounded-xl bg-slate-50 border border-slate-200 px-3.5 py-2.5 text-xs text-slate-700">
                <span className="font-semibold">Route:</span>{' '}
                {view.originLabel || 'Origin'} → {view.destinationLabel || 'Destination'}
              </div>
            )}

            {view?.deviationActive && (
              <div className="rounded-xl bg-amber-50 border border-amber-300 px-4 py-2.5 text-xs text-amber-900 flex items-center gap-2">
                <AlertTriangle className="h-4 w-4 text-amber-600" />
                Route deviation alert active on this journey.
              </div>
            )}

            <SafeRouteMap
              currentPosition={
                view?.latestLatitude != null && view?.latestLongitude != null
                  ? { lat: view.latestLatitude, lng: view.latestLongitude }
                  : null
              }
            />

            <div className="text-xs text-slate-600 flex items-center gap-2">
              <MapPin className="h-4 w-4 text-indigo-600" />
              {view?.lastUpdatedAt
                ? `${wsState === 'LIVE' ? 'Live update' : 'Last known (not live)'}: ${new Date(view.lastUpdatedAt).toLocaleString()} (±${Math.round(view.accuracyMeters ?? 0)}m)`
                : 'Awaiting first location update from journey owner.'}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
