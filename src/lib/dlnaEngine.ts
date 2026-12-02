export type DeviceConnectionStatus =
  | 'DISCOVERED'
  | 'CONNECTING'
  | 'CONNECTED'
  | 'UNSUPPORTED'
  | 'UNREACHABLE';

export type AppConnectionPhase =
  | 'Not Connected'
  | 'Checking Network'
  | 'Scanning'
  | 'Devices Found'
  | 'Connecting'
  | 'Connected'
  | 'Preparing Media'
  | 'Casting'
  | 'Paused'
  | 'Connection Lost'
  | 'Error';

export interface DeviceCapabilities {
  hasAvTransport: boolean;
  hasRenderingControl: boolean;
  hasConnectionManager: boolean;
  supportedMimeTypes: string[];
  supportsSeek: boolean;
  supportsVolumeControl: boolean;
  supportsMute: boolean;
  supportsPowerControl: boolean;
  supportsChannelControl: boolean;
  supportsDpadNavigation: boolean;
}

export interface CastDevice {
  udn: string;
  friendlyName: string;
  manufacturer?: string;
  modelName?: string;
  ipAddress: string;
  controlPort?: number;
  capabilities: DeviceCapabilities;
  lastSeenTimestampMs: number;
  connectionStatus: DeviceConnectionStatus;
}

export interface RecentDevice {
  udn: string;
  friendlyName: string;
  manufacturer?: string;
  modelName?: string;
  lastConnectedAtMs: number;
}

export type CastSessionResult =
  | 'ACTIVE'
  | 'COMPLETED'
  | 'STOPPED'
  | 'INTERRUPTED'
  | 'FAILED';

export interface CastingHistoryEntry {
  id: string;
  mediaDisplayName: string;
  mediaType: MediaType;
  connectedTvName: string;
  startedAtMs: number;
  sessionResult: CastSessionResult;
}

export type MediaType = 'VIDEO' | 'PHOTO' | 'AUDIO';

export interface MediaItem {
  id: string;
  objectUrl: string;
  displayName: string;
  mimeType: string;
  sizeBytes: number;
  mediaType: MediaType;
  durationMs: number;
  width?: number;
  height?: number;
  extension: string;
}

export type TransportState =
  | 'IDLE'
  | 'TRANSITIONING'
  | 'PLAYING'
  | 'PAUSED'
  | 'STOPPED'
  | 'UNKNOWN';

export interface PlaybackState {
  transportState: TransportState;
  positionMs: number;
  durationMs: number;
  volumePercent: number | null;
  isMuted: boolean;
  canSeek: boolean;
  canControlVolume: boolean;
}

export type CastErrorCode =
  | 'NO_TV_FOUND'
  | 'CONNECTION_LOST'
  | 'UNSUPPORTED_TV'
  | 'UNSUPPORTED_MEDIA'
  | 'WIFI_DISCONNECTED'
  | 'MEDIA_SERVER_ERROR'
  | 'PLAYBACK_FAILED';

export interface CastError {
  code: CastErrorCode;
  title: string;
  message: string;
  primaryActionLabel: string;
  secondaryActionLabel?: string;
}

export interface HttpRangeResult {
  kind: 'FULL_CONTENT' | 'PARTIAL_CONTENT' | 'UNSATISFIABLE';
  start?: number;
  endInclusive?: number;
  contentLength?: number;
}

export const SUPPORTED_VIDEO_MIMES = new Set([
  'video/mp4',
  'video/x-matroska',
  'video/quicktime',
  'video/x-msvideo',
  'video/webm',
]);

export const SUPPORTED_PHOTO_MIMES = new Set([
  'image/jpeg',
  'image/jpg',
  'image/png',
  'image/webp',
]);

export const SUPPORTED_AUDIO_MIMES = new Set([
  'audio/mpeg',
  'audio/mp4',
  'audio/aac',
  'audio/wav',
  'audio/flac',
]);

export function deduplicateDevices(
  existing: CastDevice[],
  incoming: CastDevice
): CastDevice[] {
  const map = new Map<string, CastDevice>();
  for (const item of existing) {
    map.set(item.udn, item);
  }
  const prev = map.get(incoming.udn);
  map.set(incoming.udn, {
    ...incoming,
    connectionStatus:
      prev?.connectionStatus === 'CONNECTED'
        ? 'CONNECTED'
        : incoming.connectionStatus,
  });
  return Array.from(map.values()).sort((a, b) =>
    a.friendlyName.toLowerCase().localeCompare(b.friendlyName.toLowerCase())
  );
}

export function recordRecentDevice(
  existing: RecentDevice[],
  incoming: RecentDevice,
  maxItems = 10
): RecentDevice[] {
  const filtered = existing.filter((item) => item.udn !== incoming.udn);
  return [incoming, ...filtered].slice(0, maxItems);
}

export function recordCastingHistory(
  existing: CastingHistoryEntry[],
  incoming: CastingHistoryEntry,
  maxItems = 30
): CastingHistoryEntry[] {
  const filtered = existing.filter((item) => item.id !== incoming.id);
  return [incoming, ...filtered].slice(0, maxItems);
}

export function updateCastingHistoryResult(
  existing: CastingHistoryEntry[],
  sessionId: string,
  result: CastSessionResult
): CastingHistoryEntry[] {
  return existing.map((entry) =>
    entry.id === sessionId ? { ...entry, sessionResult: result } : entry
  );
}

export function parseHttpRangeHeader(
  rangeHeader: string | null | undefined,
  totalLength: number
): HttpRangeResult {
  if (!rangeHeader || !rangeHeader.trim()) {
    return { kind: 'FULL_CONTENT' };
  }
  if (totalLength <= 0) {
    return { kind: 'UNSATISFIABLE' };
  }

  const trimmed = rangeHeader.trim();
  if (!trimmed.toLowerCase().startsWith('bytes=')) {
    return { kind: 'FULL_CONTENT' };
  }

  const spec = trimmed.slice(6).split(',')[0]?.trim() ?? '';
  const dashIdx = spec.indexOf('-');
  if (dashIdx === -1) {
    return { kind: 'UNSATISFIABLE' };
  }

  const startPart = spec.slice(0, dashIdx).trim();
  const endPart = spec.slice(dashIdx + 1).trim();

  if (!startPart && endPart) {
    const suffix = Number(endPart);
    if (!Number.isInteger(suffix) || suffix <= 0) {
      return { kind: 'UNSATISFIABLE' };
    }
    const start = Math.max(0, totalLength - suffix);
    const endInclusive = totalLength - 1;
    return {
      kind: 'PARTIAL_CONTENT',
      start,
      endInclusive,
      contentLength: endInclusive - start + 1,
    };
  }

  if (startPart && !endPart) {
    const start = Number(startPart);
    if (!Number.isInteger(start) || start < 0 || start >= totalLength) {
      return { kind: 'UNSATISFIABLE' };
    }
    const endInclusive = totalLength - 1;
    return {
      kind: 'PARTIAL_CONTENT',
      start,
      endInclusive,
      contentLength: endInclusive - start + 1,
    };
  }

  if (startPart && endPart) {
    const start = Number(startPart);
    const requestedEnd = Number(endPart);
    if (
      !Number.isInteger(start) ||
      !Number.isInteger(requestedEnd) ||
      start < 0 ||
      start >= totalLength ||
      requestedEnd < start
    ) {
      return { kind: 'UNSATISFIABLE' };
    }
    const endInclusive = Math.min(requestedEnd, totalLength - 1);
    return {
      kind: 'PARTIAL_CONTENT',
      start,
      endInclusive,
      contentLength: endInclusive - start + 1,
    };
  }

  return { kind: 'UNSATISFIABLE' };
}

export function validateMediaForDevice(
  media: MediaItem,
  device: CastDevice
): { ok: true } | { ok: false; error: CastError } {
  if (!device.capabilities.hasAvTransport) {
    return {
      ok: false,
      error: {
        code: 'UNSUPPORTED_TV',
        title: 'Unsupported Device',
        message: `${device.friendlyName} does not expose the required DLNA AVTransport playback services.`,
        primaryActionLabel: 'Choose Another Device',
        secondaryActionLabel: 'Compatibility Guide',
      },
    };
  }

  const mime = media.mimeType.toLowerCase();
  const isKnown =
    SUPPORTED_VIDEO_MIMES.has(mime) ||
    SUPPORTED_PHOTO_MIMES.has(mime) ||
    SUPPORTED_AUDIO_MIMES.has(mime);

  if (!isKnown) {
    return {
      ok: false,
      error: {
        code: 'UNSUPPORTED_MEDIA',
        title: 'Unsupported Media',
        message: `This TV may not support the format or codec used by ${media.displayName}.`,
        primaryActionLabel: 'Pick Another File',
        secondaryActionLabel: 'Back to Home',
      },
    };
  }

  if (
    device.capabilities.supportedMimeTypes.length > 0 &&
    !device.capabilities.supportedMimeTypes.includes(mime)
  ) {
    return {
      ok: false,
      error: {
        code: 'UNSUPPORTED_MEDIA',
        title: 'Unsupported Media',
        message: `${device.friendlyName} reported no decoder profile for ${mime}.`,
        primaryActionLabel: 'Pick Another File',
        secondaryActionLabel: 'Back to Home',
      },
    };
  }

  return { ok: true };
}

export function formatDurationMs(durationMs: number): string {
  const totalSec = Math.max(0, Math.floor(durationMs / 1000));
  const hrs = Math.floor(totalSec / 3600);
  const mins = Math.floor((totalSec % 3600) / 60);
  const secs = totalSec % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  return hrs > 0
    ? `${hrs}:${pad(mins)}:${pad(secs)}`
    : `${pad(mins)}:${pad(secs)}`;
}

export function formatFileSize(bytes: number): string {
  if (bytes <= 0) return '0 B';
  const kb = bytes / 1024;
  const mb = kb / 1024;
  const gb = mb / 1024;
  if (gb >= 1) return `${gb.toFixed(2)} GB`;
  if (mb >= 1) return `${mb.toFixed(1)} MB`;
  return `${Math.max(1, Math.round(kb))} KB`;
}

export function createCastError(
  code: CastErrorCode,
  contextLabel?: string
): CastError {
  switch (code) {
    case 'NO_TV_FOUND':
      return {
        code,
        title: 'No TV Found',
        message:
          'Make sure your TV is switched on and connected to the same WiFi network.',
        primaryActionLabel: 'Rescan',
        secondaryActionLabel: 'WiFi Troubleshooting',
      };
    case 'CONNECTION_LOST':
      return {
        code,
        title: 'Connection Lost',
        message: `Your connection to ${contextLabel ?? 'the TV'} was interrupted.`,
        primaryActionLabel: 'Try Again',
        secondaryActionLabel: 'Choose Another Device',
      };
    case 'UNSUPPORTED_TV':
      return {
        code,
        title: 'Unsupported Device',
        message: `${contextLabel ?? 'This TV'} does not expose the required DLNA playback services.`,
        primaryActionLabel: 'Choose Another Device',
        secondaryActionLabel: 'Compatibility Guide',
      };
    case 'UNSUPPORTED_MEDIA':
      return {
        code,
        title: 'Unsupported Media',
        message: `This TV may not support the format or codec used by ${contextLabel ?? 'this file'}.`,
        primaryActionLabel: 'Pick Another File',
        secondaryActionLabel: 'Back to Home',
      };
    case 'WIFI_DISCONNECTED':
      return {
        code,
        title: 'WiFi Disconnected',
        message: 'Connect your phone to the same WiFi network as your TV.',
        primaryActionLabel: 'Retry Connection',
        secondaryActionLabel: 'Network Diagnostics',
      };
    case 'MEDIA_SERVER_ERROR':
      return {
        code,
        title: 'Unable to Share Media',
        message:
          'ShreeCast could not make this file available to your TV over the local network.',
        primaryActionLabel: 'Try Again',
        secondaryActionLabel: 'Back to Home',
      };
    case 'PLAYBACK_FAILED':
      return {
        code,
        title: 'Playback Failed',
        message:
          contextLabel ?? 'The TV could not start playing this media.',
        primaryActionLabel: 'Retry Playback',
        secondaryActionLabel: 'Choose Another Device',
      };
  }
}
