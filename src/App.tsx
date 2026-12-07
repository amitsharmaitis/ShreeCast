import React, { useEffect, useState } from 'react';
import { Cast, Gamepad2, Home, Settings } from 'lucide-react';
import { ConnectDeviceView } from './components/ConnectDeviceView';
import { HomeView } from './components/HomeView';
import { MediaPickerView } from './components/MediaPickerView';
import { CastingView } from './components/CastingView';
import { RemoteView } from './components/RemoteView';
import { SettingsView } from './components/SettingsView';
import { ShreeCastLogo } from './components/ShreeCastLogo';
import { ErrorView } from './components/ErrorView';
import {
  VirtualTvPanel,
  type ProtocolLogEntry,
} from './components/VirtualTvPanel';
import {
  createCastError,
  deduplicateDevices,
  recordCastingHistory,
  recordRecentDevice,
  updateCastingHistoryResult,
  validateMediaForDevice,
  type AppConnectionPhase,
  type CastDevice,
  type CastError,
  type CastingHistoryEntry,
  type MediaItem,
  type MediaType,
  type PlaybackState,
  type RecentDevice,
} from './lib/dlnaEngine';
import { type QrScanResult } from './lib/qrParser';

type ActiveRoute =
  | 'connect'
  | 'home'
  | 'picker_video'
  | 'picker_photo'
  | 'picker_audio'
  | 'casting'
  | 'remote'
  | 'settings'
  | 'error';

const STORAGE_KEY_SAVED_TV = 'shreecast_saved_tv';
const STORAGE_KEY_RECENT_DEVICES = 'shreecast_recent_devices';
const STORAGE_KEY_CAST_HISTORY = 'shreecast_cast_history';
const STORAGE_KEY_THEME = 'shreecast_dark_mode';
const STORAGE_KEY_SETTINGS = 'shreecast_settings';

function nowTimestamp(): string {
  return new Date().toLocaleTimeString('en-US', {
    hour12: false,
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  });
}

function readStoredJson<T>(key: string, fallback: T): T {
  if (typeof window === 'undefined') return fallback;
  try {
    const raw = localStorage.getItem(key);
    return raw ? (JSON.parse(raw) as T) : fallback;
  } catch {
    return fallback;
  }
}

async function readRealMediaDurationMs(
  objectUrl: string,
  kind: MediaType
): Promise<number> {
  if (kind === 'PHOTO') return 0;
  return new Promise((resolve) => {
    const el = document.createElement(kind === 'VIDEO' ? 'video' : 'audio');
    el.preload = 'metadata';
    const cleanup = () => {
      el.removeAttribute('src');
      el.load();
    };
    el.onloadedmetadata = () => {
      const dur = Number.isFinite(el.duration) ? Math.round(el.duration * 1000) : 0;
      cleanup();
      resolve(dur);
    };
    el.onerror = () => {
      cleanup();
      resolve(0);
    };
    el.src = objectUrl;
  });
}

export default function App() {
  const [isDark, setIsDark] = useState<boolean>(() => {
    if (typeof window === 'undefined') return false;
    return localStorage.getItem(STORAGE_KEY_THEME) === 'true';
  });

  const [route, setRoute] = useState<ActiveRoute>('home');
  const [devices, setDevices] = useState<CastDevice[]>([]);
  const [selectedUdn, setSelectedUdn] = useState<string | null>(null);
  const [connectedDevice, setConnectedDevice] = useState<CastDevice | null>(
    null
  );

  const [savedDevice, setSavedDevice] = useState<{
    udn: string;
    friendlyName: string;
  } | null>(() => readStoredJson(STORAGE_KEY_SAVED_TV, null));

  const [recentDevices, setRecentDevices] = useState<RecentDevice[]>(() =>
    readStoredJson<RecentDevice[]>(STORAGE_KEY_RECENT_DEVICES, [])
  );

  const [castingHistory, setCastingHistory] = useState<CastingHistoryEntry[]>(
    () => readStoredJson<CastingHistoryEntry[]>(STORAGE_KEY_CAST_HISTORY, [])
  );

  const [isScanning, setIsScanning] = useState(false);
  const [isConnecting, setIsConnecting] = useState(false);
  const [connectionError, setConnectionError] = useState<string | null>(null);
  const [connectionPhase, setConnectionPhase] =
    useState<AppConnectionPhase>('Not Connected');

  const [isWifiConnected, setIsWifiConnected] = useState<boolean>(() =>
    typeof navigator !== 'undefined' ? navigator.onLine : true
  );

  const storedSettings = readStoredJson<{
    autoReconnect: boolean;
    discoveryTimeoutSec: number;
  }>(STORAGE_KEY_SETTINGS, {
    autoReconnect: true,
    discoveryTimeoutSec: 10,
  });

  const [autoReconnect, setAutoReconnect] = useState<boolean>(
    storedSettings.autoReconnect
  );
  const [discoveryTimeoutSec, setDiscoveryTimeoutSec] = useState<number>(
    storedSettings.discoveryTimeoutSec
  );

  const [videoItems, setVideoItems] = useState<MediaItem[]>([]);
  const [photoItems, setPhotoItems] = useState<MediaItem[]>([]);
  const [audioItems, setAudioItems] = useState<MediaItem[]>([]);

  const [activePlaylist, setActivePlaylist] = useState<MediaItem[]>([]);
  const [activeIndex, setActiveIndex] = useState(0);
  const [activeMediaUrl, setActiveMediaUrl] = useState<string | null>(null);
  const [activeSessionId, setActiveSessionId] = useState<string | null>(null);
  const [playback, setPlayback] = useState<PlaybackState>({
    transportState: 'IDLE',
    positionMs: 0,
    durationMs: 0,
    volumePercent: null,
    isMuted: false,
    canSeek: false,
    canControlVolume: false,
  });

  const [activeError, setActiveError] = useState<CastError | null>(null);
  const [protocolLogs, setProtocolLogs] = useState<ProtocolLogEntry[]>([]);

  const appendLog = (
    direction: ProtocolLogEntry['direction'],
    summary: string
  ) => {
    setProtocolLogs((prev) => [
      {
        id: `${Date.now()}-${Math.random().toString(16).slice(2)}`,
        timestamp: nowTimestamp(),
        direction,
        summary,
      },
      ...prev.slice(0, 29),
    ]);
  };

  useEffect(() => {
    document.documentElement.classList.toggle('dark', isDark);
    localStorage.setItem(STORAGE_KEY_THEME, String(isDark));
  }, [isDark]);

  useEffect(() => {
    localStorage.setItem(
      STORAGE_KEY_SETTINGS,
      JSON.stringify({ autoReconnect, discoveryTimeoutSec })
    );
  }, [autoReconnect, discoveryTimeoutSec]);

  useEffect(() => {
    const handleOnline = () => setIsWifiConnected(true);
    const handleOffline = () => setIsWifiConnected(false);
    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);
    return () => {
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
    };
  }, []);

  const runDiscoveryScan = () => {
    setConnectionError(null);
    setSelectedUdn(null);

    if (!isWifiConnected) {
      setDevices([]);
      setConnectionPhase('Error');
      appendLog('RUNTIME', 'Discovery skipped: device appears offline');
      return;
    }

    setIsScanning(true);
    setConnectionPhase('Scanning');
    appendLog(
      'PHONE → TV',
      'SSDP M-SEARCH requested (browser sandboxing blocks raw UDP 239.255.255.250:1900; native Android uses jUPnP)'
    );

    window.setTimeout(() => {
      setDevices([]);
      setIsScanning(false);
      setConnectionPhase(connectedDevice ? 'Connected' : 'Not Connected');
      appendLog('RUNTIME', 'Scan finished: 0 DLNA MediaRenderer TVs discovered');
    }, 450);
  };

  useEffect(() => {
    if (playback.transportState !== 'PLAYING' || !activeMediaUrl) return;
    const activeMedia = activePlaylist[activeIndex];
    if (!activeMedia || activeMedia.mediaType === 'PHOTO') return;

    const timer = window.setInterval(() => {
      setPlayback((prev) => {
        if (prev.transportState !== 'PLAYING' || prev.durationMs <= 0) return prev;
        const nextPos = prev.positionMs + 1000;
        if (nextPos >= prev.durationMs) {
          if (activeSessionId) {
            setCastingHistory((hist) => {
              const updated = updateCastingHistoryResult(
                hist,
                activeSessionId,
                'COMPLETED'
              );
              localStorage.setItem(
                STORAGE_KEY_CAST_HISTORY,
                JSON.stringify(updated)
              );
              return updated;
            });
          }
          return { ...prev, positionMs: 0, transportState: 'STOPPED' };
        }
        return { ...prev, positionMs: nextPos };
      });
    }, 1000);

    return () => window.clearInterval(timer);
  }, [playback.transportState, activeMediaUrl, activePlaylist, activeIndex, activeSessionId]);

  const handleContinueConnect = () => {
    const target = devices.find((d) => d.udn === selectedUdn);
    if (!target) return;

    if (!target.capabilities.hasAvTransport) {
      setConnectionPhase('Error');
      setActiveError(createCastError('UNSUPPORTED_TV', target.friendlyName));
      setRoute('error');
      return;
    }

    setIsConnecting(true);
    setConnectionError(null);
    setConnectionPhase('Connecting');
    appendLog(
      'PHONE → TV',
      `GetTransportInfo(${target.ipAddress}) verifying AVTransport service`
    );

    const connected: CastDevice = {
      ...target,
      connectionStatus: 'CONNECTED',
    };
    const now = Date.now();
    setConnectedDevice(connected);

    const summary = {
      udn: connected.udn,
      friendlyName: connected.friendlyName,
    };
    setSavedDevice(summary);
    localStorage.setItem(STORAGE_KEY_SAVED_TV, JSON.stringify(summary));

    setRecentDevices((prev) => {
      const updated = recordRecentDevice(prev, {
        udn: connected.udn,
        friendlyName: connected.friendlyName,
        manufacturer: connected.manufacturer,
        modelName: connected.modelName,
        lastConnectedAtMs: now,
      });
      localStorage.setItem(STORAGE_KEY_RECENT_DEVICES, JSON.stringify(updated));
      return updated;
    });

    setIsConnecting(false);
    setConnectionPhase('Connected');
    appendLog('TV → PHONE', `Connected to ${connected.friendlyName}`);
    setRoute('home');
  };

  const handleQrDecoded = (result: QrScanResult) => {
    if (result.kind === 'WIFI_CONFIG') {
      appendLog(
        'RUNTIME',
        `QR Wi-Fi config detected: SSID="${result.ssid}" (${result.security})`
      );
      return;
    }

    if (result.kind === 'TV_PAIRING') {
      const udn =
        result.udn ??
        `uuid:qr-${result.ipAddress.replace(/\./g, '-')}-${result.port ?? 1932}`;
      const pairedDevice: CastDevice = {
        udn,
        friendlyName: result.friendlyName ?? `Paired TV (${result.ipAddress})`,
        manufacturer: result.manufacturer ?? 'DLNA QR Pair',
        modelName: result.modelName,
        ipAddress: result.ipAddress,
        controlPort: result.port,
        capabilities: {
          hasAvTransport: true,
          hasRenderingControl: true,
          hasConnectionManager: true,
          supportedMimeTypes: [],
          supportsSeek: true,
          supportsVolumeControl: true,
          supportsMute: true,
          supportsPowerControl: false,
          supportsChannelControl: false,
          supportsDpadNavigation: false,
        },
        lastSeenTimestampMs: Date.now(),
        connectionStatus: 'DISCOVERED',
      };
      setDevices((prev) => deduplicateDevices(prev, pairedDevice));
      setSelectedUdn(udn);
      setConnectionError(null);
      setConnectionPhase('Devices Found');
      appendLog(
        'PHONE → TV',
        `QR direct TV pairing target added: ${pairedDevice.friendlyName} (${pairedDevice.ipAddress})`
      );
    }
  };

  const startCastSession = (items: MediaItem[], startIndex: number) => {
    const media = items[startIndex];
    if (!media) return;

    if (!isWifiConnected) {
      setConnectionPhase('Error');
      setActiveError(createCastError('WIFI_DISCONNECTED'));
      setRoute('error');
      return;
    }

    if (!connectedDevice) {
      setRoute('connect');
      runDiscoveryScan();
      return;
    }

    setConnectionPhase('Preparing Media');
    const validation = validateMediaForDevice(media, connectedDevice);
    if (!validation.ok) {
      setConnectionPhase('Error');
      setActiveError(validation.error);
      appendLog(
        'TV → PHONE',
        `Rejected ${media.displayName}: ${validation.error.code}`
      );
      setRoute('error');
      return;
    }

    const sessionId = `session-${Date.now()}`;
    setActivePlaylist(items);
    setActiveIndex(startIndex);
    setActiveMediaUrl(media.objectUrl);
    setActiveSessionId(sessionId);
    setPlayback({
      transportState: 'PLAYING',
      positionMs: 0,
      durationMs: media.durationMs,
      volumePercent: null,
      isMuted: false,
      canSeek: media.mediaType !== 'PHOTO' && connectedDevice.capabilities.supportsSeek,
      canControlVolume: connectedDevice.capabilities.supportsVolumeControl,
    });

    setCastingHistory((prev) => {
      const updated = recordCastingHistory(prev, {
        id: sessionId,
        mediaDisplayName: media.displayName,
        mediaType: media.mediaType,
        connectedTvName: connectedDevice.friendlyName,
        startedAtMs: Date.now(),
        sessionResult: 'ACTIVE',
      });
      localStorage.setItem(STORAGE_KEY_CAST_HISTORY, JSON.stringify(updated));
      return updated;
    });

    setConnectionPhase('Casting');
    appendLog('PHONE → TV', `SetAVTransportURI -> ${media.displayName}`);
    setRoute('casting');
  };

  const handleStopCasting = () => {
    if (connectedDevice) {
      appendLog('PHONE → TV', 'Stop(InstanceID=0)');
    }
    if (activeSessionId) {
      setCastingHistory((prev) => {
        const updated = updateCastingHistoryResult(
          prev,
          activeSessionId,
          'STOPPED'
        );
        localStorage.setItem(STORAGE_KEY_CAST_HISTORY, JSON.stringify(updated));
        return updated;
      });
    }
    setActiveSessionId(null);
    setActiveMediaUrl(null);
    setActivePlaylist([]);
    setActiveIndex(0);
    setPlayback({
      transportState: 'STOPPED',
      positionMs: 0,
      durationMs: 0,
      volumePercent: null,
      isMuted: false,
      canSeek: false,
      canControlVolume: false,
    });
    setConnectionPhase(connectedDevice ? 'Connected' : 'Not Connected');
    setRoute('home');
  };

  const handleLocalFilesPicked = async (files: FileList, kind: MediaType) => {
    const picked: MediaItem[] = await Promise.all(
      Array.from(files).map(async (file) => {
        const ext = file.name.split('.').pop()?.toLowerCase() ?? 'bin';
        const objectUrl = URL.createObjectURL(file);
        const durationMs = await readRealMediaDurationMs(objectUrl, kind);
        return {
          id: `local-${Date.now()}-${Math.random().toString(16).slice(2)}`,
          objectUrl,
          displayName: file.name,
          mimeType: file.type || (kind === 'VIDEO' ? 'video/mp4' : 'image/jpeg'),
          sizeBytes: file.size,
          mediaType: kind,
          durationMs,
          extension: ext,
        };
      })
    );

    if (kind === 'VIDEO') {
      setVideoItems((prev) => [...picked, ...prev]);
      setRoute('picker_video');
    } else if (kind === 'PHOTO') {
      setPhotoItems((prev) => [...picked, ...prev]);
      setRoute('picker_photo');
    } else {
      setAudioItems((prev) => [...picked, ...prev]);
      setRoute('picker_audio');
    }
  };

  const handleResetAppData = () => {
    [...videoItems, ...photoItems, ...audioItems].forEach((item) => {
      if (item.objectUrl.startsWith('blob:')) {
        URL.revokeObjectURL(item.objectUrl);
      }
    });

    localStorage.removeItem(STORAGE_KEY_SAVED_TV);
    localStorage.removeItem(STORAGE_KEY_RECENT_DEVICES);
    localStorage.removeItem(STORAGE_KEY_CAST_HISTORY);
    localStorage.removeItem(STORAGE_KEY_SETTINGS);
    localStorage.removeItem(STORAGE_KEY_THEME);

    setIsDark(false);
    setAutoReconnect(true);
    setDiscoveryTimeoutSec(10);
    setDevices([]);
    setSelectedUdn(null);
    setConnectedDevice(null);
    setSavedDevice(null);
    setRecentDevices([]);
    setCastingHistory([]);
    setVideoItems([]);
    setPhotoItems([]);
    setAudioItems([]);
    setActivePlaylist([]);
    setActiveIndex(0);
    setActiveMediaUrl(null);
    setActiveSessionId(null);
    setActiveError(null);
    setProtocolLogs([]);
    setPlayback({
      transportState: 'IDLE',
      positionMs: 0,
      durationMs: 0,
      volumePercent: null,
      isMuted: false,
      canSeek: false,
      canControlVolume: false,
    });
    setConnectionPhase('Not Connected');
    setRoute('home');
  };

  const activeMedia = activePlaylist[activeIndex] ?? null;
  const showBottomTabs =
    route === 'home' || route === 'remote' || route === 'settings';

  return (
    <div className="min-h-screen bg-[#F7F8FC] dark:bg-[#0E1324] text-[#151B35] dark:text-[#F3F6FC] flex flex-col">
      {/* Desktop Top Bar */}
      <header className="hidden lg:flex items-center justify-between gap-8 px-8 h-16 bg-white dark:bg-[#161D35] border-b border-[#E7EAF2] dark:border-[#27314F] shrink-0">
        <a
          href="#top"
          onClick={(e) => {
            e.preventDefault();
            setRoute('home');
          }}
          className="flex items-center gap-2.5 font-display text-xl font-extrabold text-[#2962FF] tracking-tight whitespace-nowrap shrink-0"
        >
          <ShreeCastLogo className="w-8 h-8 shrink-0" />
          <span>ShreeCast</span>
        </a>

        <nav
          aria-label="Primary studio navigation"
          className="flex items-center gap-6 text-sm font-medium text-[#737B91] dark:text-[#9BA5C2]"
        >
          <button
            type="button"
            onClick={() => {
              setRoute('connect');
              runDiscoveryScan();
            }}
            className={`hover:text-[#151B35] dark:hover:text-white transition-colors whitespace-nowrap shrink-0 ${
              route === 'connect' ? 'text-[#2962FF] font-semibold' : ''
            }`}
          >
            Connect Device
          </button>
          <button
            type="button"
            onClick={() => setRoute('home')}
            className={`hover:text-[#151B35] dark:hover:text-white transition-colors whitespace-nowrap shrink-0 ${
              route === 'home' ? 'text-[#2962FF] font-semibold' : ''
            }`}
          >
            Home Dashboard
          </button>
          <button
            type="button"
            onClick={() => setRoute('remote')}
            className={`hover:text-[#151B35] dark:hover:text-white transition-colors whitespace-nowrap shrink-0 ${
              route === 'remote' ? 'text-[#2962FF] font-semibold' : ''
            }`}
          >
            Remote Control
          </button>
          <button
            type="button"
            onClick={() => setRoute('settings')}
            className={`hover:text-[#151B35] dark:hover:text-white transition-colors whitespace-nowrap shrink-0 ${
              route === 'settings' ? 'text-[#2962FF] font-semibold' : ''
            }`}
          >
            Settings
          </button>
        </nav>

        <button
          type="button"
          onClick={() => {
            setRoute('connect');
            runDiscoveryScan();
          }}
          className="px-4 py-2 rounded-xl bg-[#2962FF] hover:bg-[#1E54E8] text-white text-xs font-semibold transition-colors whitespace-nowrap shrink-0"
        >
          Scan WiFi TVs
        </button>
      </header>

      {/* Main Content */}
      <main className="flex-1 max-w-7xl w-full mx-auto lg:px-8 lg:py-6 grid grid-cols-1 lg:grid-cols-12 gap-6 items-stretch">
        {/* Mobile App Viewport */}
        <div className="lg:col-span-5 xl:col-span-4 flex justify-center">
          <div className="w-full lg:max-w-[400px] h-[100dvh] lg:h-[760px] bg-[#F7F8FC] dark:bg-[#0E1324] lg:rounded-[28px] lg:border lg:border-[#E7EAF2] lg:dark:border-[#27314F] lg:shadow-lg overflow-hidden flex flex-col">
            {showBottomTabs && (
              <header className="flex items-center justify-between px-5 h-14 shrink-0 bg-[#F7F8FC] dark:bg-[#0E1324]">
                <button
                  type="button"
                  onClick={() => setRoute('home')}
                  className="flex items-center gap-2.5 text-left"
                >
                  <ShreeCastLogo className="w-8 h-8 shrink-0" />
                  <span className="font-display text-xl font-extrabold text-[#2962FF] tracking-tight">
                    ShreeCast
                  </span>
                </button>

                <button
                  type="button"
                  onClick={() => {
                    setRoute('connect');
                    runDiscoveryScan();
                  }}
                  aria-label="Connect or switch TV"
                  className="relative w-11 h-11 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10 transition-colors"
                >
                  <Cast
                    className={`w-5 h-5 ${
                      connectedDevice
                        ? 'text-[#00BFA5]'
                        : 'text-[#151B35] dark:text-[#F3F6FC]'
                    }`}
                  />
                  {connectedDevice && (
                    <span
                      aria-hidden="true"
                      className="absolute top-2.5 right-2.5 w-2 h-2 rounded-full bg-[#00BFA5]"
                    />
                  )}
                </button>
              </header>
            )}

            <div className="flex-1 min-h-0 overflow-hidden">
              {route === 'connect' && (
                <ConnectDeviceView
                  devices={devices}
                  selectedUdn={selectedUdn}
                  isScanning={isScanning}
                  isConnecting={isConnecting}
                  isWifiConnected={isWifiConnected}
                  canNavigateBack
                  connectionError={connectionError}
                  onBack={() => setRoute('home')}
                  onRescan={runDiscoveryScan}
                  onSelectDevice={(udn) => setSelectedUdn(udn)}
                  onQrDecoded={handleQrDecoded}
                  onContinue={handleContinueConnect}
                  onConnectLater={() => setRoute('home')}
                />
              )}

              {route === 'home' && (
                <HomeView
                  connectedDevice={connectedDevice}
                  recentDevices={recentDevices}
                  castingHistory={castingHistory}
                  activeMedia={activeMedia}
                  onOpenConnect={() => {
                    setRoute('connect');
                    runDiscoveryScan();
                  }}
                  onOpenVideoPicker={() => setRoute('picker_video')}
                  onOpenPhotoPicker={() => setRoute('picker_photo')}
                  onOpenAudioPicker={() => setRoute('picker_audio')}
                  onOpenCasting={() => setRoute('casting')}
                  onLocalFilesPicked={handleLocalFilesPicked}
                />
              )}

              {route === 'picker_video' && (
                <MediaPickerView
                  mediaType="VIDEO"
                  items={videoItems}
                  hasConnectedDevice={Boolean(connectedDevice)}
                  onBack={() => setRoute('home')}
                  onSelectItemToCast={startCastSession}
                  onLocalFilesAdded={handleLocalFilesPicked}
                />
              )}

              {route === 'picker_photo' && (
                <MediaPickerView
                  mediaType="PHOTO"
                  items={photoItems}
                  hasConnectedDevice={Boolean(connectedDevice)}
                  onBack={() => setRoute('home')}
                  onSelectItemToCast={startCastSession}
                  onLocalFilesAdded={handleLocalFilesPicked}
                />
              )}

              {route === 'picker_audio' && (
                <MediaPickerView
                  mediaType="AUDIO"
                  items={audioItems}
                  hasConnectedDevice={Boolean(connectedDevice)}
                  onBack={() => setRoute('home')}
                  onSelectItemToCast={startCastSession}
                  onLocalFilesAdded={handleLocalFilesPicked}
                />
              )}

              {route === 'casting' && connectedDevice && activeMediaUrl && (
                <CastingView
                  device={connectedDevice}
                  playlist={activePlaylist}
                  currentIndex={activeIndex}
                  playback={playback}
                  mediaUrl={activeMediaUrl}
                  onBack={() => setRoute('home')}
                  onTogglePlayPause={() => {
                    const next =
                      playback.transportState === 'PLAYING'
                        ? 'PAUSED'
                        : 'PLAYING';
                    setConnectionPhase(next === 'PAUSED' ? 'Paused' : 'Casting');
                    appendLog(
                      'PHONE → TV',
                      next === 'PAUSED' ? 'Pause(InstanceID=0)' : 'Play(InstanceID=0)'
                    );
                    setPlayback((p) => ({ ...p, transportState: next }));
                  }}
                  onSeek={(posMs) => {
                    appendLog(
                      'PHONE → TV',
                      `Seek(REL_TIME=${Math.round(posMs / 1000)}s)`
                    );
                    setPlayback((p) => ({ ...p, positionMs: posMs }));
                  }}
                  onVolumeChange={(vol) => {
                    appendLog('PHONE → TV', `SetVolume(${vol}%)`);
                    setPlayback((p) => ({ ...p, volumePercent: vol }));
                  }}
                  onToggleMute={() => {
                    const nextMute = !playback.isMuted;
                    appendLog('PHONE → TV', `SetMute(${nextMute})`);
                    setPlayback((p) => ({ ...p, isMuted: nextMute }));
                  }}
                  onPrevious={() => {
                    if (activeIndex > 0)
                      startCastSession(activePlaylist, activeIndex - 1);
                  }}
                  onNext={() => {
                    if (activeIndex < activePlaylist.length - 1) {
                      startCastSession(activePlaylist, activeIndex + 1);
                    }
                  }}
                  onStopCasting={handleStopCasting}
                />
              )}

              {route === 'remote' && (
                <RemoteView
                  connectedDevice={connectedDevice}
                  hasActiveCast={Boolean(activeMediaUrl)}
                  playback={playback}
                  onBack={() => setRoute('home')}
                  onTogglePlayPause={() => {
                    const next =
                      playback.transportState === 'PLAYING'
                        ? 'PAUSED'
                        : 'PLAYING';
                    setConnectionPhase(next === 'PAUSED' ? 'Paused' : 'Casting');
                    appendLog(
                      'PHONE → TV',
                      next === 'PAUSED' ? 'Pause()' : 'Play()'
                    );
                    setPlayback((p) => ({ ...p, transportState: next }));
                  }}
                  onSeekRelative={(deltaMs) => {
                    const target = Math.max(
                      0,
                      Math.min(
                        playback.durationMs,
                        playback.positionMs + deltaMs
                      )
                    );
                    appendLog('PHONE → TV', `Seek(${Math.round(target / 1000)}s)`);
                    setPlayback((p) => ({ ...p, positionMs: target }));
                  }}
                  onStop={handleStopCasting}
                  onVolumeStep={(delta) => {
                    if (playback.volumePercent === null) return;
                    const nextVol = Math.max(
                      0,
                      Math.min(100, playback.volumePercent + delta)
                    );
                    appendLog('PHONE → TV', `SetVolume(${nextVol}%)`);
                    setPlayback((p) => ({ ...p, volumePercent: nextVol }));
                  }}
                  onToggleMute={() => {
                    const nextMute = !playback.isMuted;
                    appendLog('PHONE → TV', `SetMute(${nextMute})`);
                    setPlayback((p) => ({ ...p, isMuted: nextMute }));
                  }}
                />
              )}

              {route === 'settings' && (
                <SettingsView
                  isDark={isDark}
                  autoReconnect={autoReconnect}
                  discoveryTimeoutSec={discoveryTimeoutSec}
                  savedDevice={savedDevice}
                  onToggleTheme={setIsDark}
                  onToggleAutoReconnect={setAutoReconnect}
                  onChangeDiscoveryTimeout={setDiscoveryTimeoutSec}
                  onForgetSavedDevice={() => {
                    setSavedDevice(null);
                    localStorage.removeItem(STORAGE_KEY_SAVED_TV);
                  }}
                  onResetAppData={handleResetAppData}
                />
              )}

              {route === 'error' && activeError && (
                <ErrorView
                  error={activeError}
                  onPrimaryAction={() => {
                    setActiveError(null);
                    if (
                      activeError.code === 'NO_TV_FOUND' ||
                      activeError.code === 'UNSUPPORTED_TV' ||
                      activeError.code === 'WIFI_DISCONNECTED'
                    ) {
                      setRoute('connect');
                      runDiscoveryScan();
                    } else if (activeError.code === 'UNSUPPORTED_MEDIA') {
                      setRoute('picker_video');
                    } else {
                      setRoute('home');
                    }
                  }}
                  onSecondaryAction={() => {
                    setActiveError(null);
                    if (activeError.code === 'CONNECTION_LOST') {
                      setRoute('connect');
                      runDiscoveryScan();
                    } else {
                      setRoute('home');
                    }
                  }}
                />
              )}
            </div>

            {/* 3-Tab Bottom Navigation */}
            {showBottomTabs && (
              <nav
                aria-label="Mobile bottom navigation"
                className="h-16 shrink-0 bg-white dark:bg-[#161D35] border-t border-[#E7EAF2] dark:border-[#27314F] grid grid-cols-3 items-center"
              >
                <button
                  type="button"
                  onClick={() => setRoute('home')}
                  className={`h-full flex flex-col items-center justify-center gap-1 text-[11px] font-semibold transition-colors ${
                    route === 'home'
                      ? 'text-[#2962FF]'
                      : 'text-[#737B91] dark:text-[#9BA5C2]'
                  }`}
                >
                  <Home className="w-5 h-5" />
                  <span>Home</span>
                </button>
                <button
                  type="button"
                  onClick={() => setRoute('remote')}
                  className={`h-full flex flex-col items-center justify-center gap-1 text-[11px] font-semibold transition-colors ${
                    route === 'remote'
                      ? 'text-[#2962FF]'
                      : 'text-[#737B91] dark:text-[#9BA5C2]'
                  }`}
                >
                  <Gamepad2 className="w-5 h-5" />
                  <span>Remote</span>
                </button>
                <button
                  type="button"
                  onClick={() => setRoute('settings')}
                  className={`h-full flex flex-col items-center justify-center gap-1 text-[11px] font-semibold transition-colors ${
                    route === 'settings'
                      ? 'text-[#2962FF]'
                      : 'text-[#737B91] dark:text-[#9BA5C2]'
                  }`}
                >
                  <Settings className="w-5 h-5" />
                  <span>Settings</span>
                </button>
              </nav>
            )}
          </div>
        </div>

        {/* Desktop Companion Column */}
        <div className="hidden lg:block lg:col-span-7 xl:col-span-8 lg:h-[760px]">
          <VirtualTvPanel
            connectedDevice={connectedDevice}
            connectionPhase={connectionPhase}
            activeMedia={activeMedia}
            mediaUrl={activeMediaUrl}
            playback={playback}
            isWifiConnected={isWifiConnected}
            protocolLogs={protocolLogs}
          />
        </div>
      </main>
    </div>
  );
}
