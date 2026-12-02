import test from 'node:test';
import assert from 'node:assert/strict';
import {
  deduplicateDevices,
  parseHttpRangeHeader,
  validateMediaForDevice,
  formatDurationMs,
  formatFileSize,
  recordRecentDevice,
  recordCastingHistory,
  updateCastingHistoryResult,
  type CastDevice,
  type MediaItem,
} from './dlnaEngine';

function makeDevice(overrides: Partial<CastDevice> = {}): CastDevice {
  return {
    udn: 'uuid:tv-1',
    friendlyName: '[TV] Samsung 7 Series (55)',
    manufacturer: 'Samsung Electronics',
    modelName: 'UE55TU7000',
    ipAddress: '192.168.1.42',
    controlPort: 9197,
    capabilities: {
      hasAvTransport: true,
      hasRenderingControl: true,
      hasConnectionManager: true,
      supportedMimeTypes: ['video/mp4', 'image/jpeg', 'image/png'],
      supportsSeek: true,
      supportsVolumeControl: true,
      supportsMute: true,
      supportsPowerControl: false,
      supportsChannelControl: false,
      supportsDpadNavigation: false,
    },
    lastSeenTimestampMs: 1_700_000_000_000,
    connectionStatus: 'DISCOVERED',
    ...overrides,
  };
}

function makeMedia(overrides: Partial<MediaItem> = {}): MediaItem {
  return {
    id: 'media-1',
    objectUrl: 'blob:local-1',
    displayName: 'Family_Trip_4K.mp4',
    mimeType: 'video/mp4',
    sizeBytes: 42_500_000,
    mediaType: 'VIDEO',
    durationMs: 125_000,
    width: 1920,
    height: 1080,
    extension: 'mp4',
    ...overrides,
  };
}

test('deduplicateDevices prevents duplicate UDN advertisements and preserves connected status', () => {
  const connected = makeDevice({
    udn: 'uuid:samsung-7',
    friendlyName: '[TV] Samsung 7 Series (55)',
    connectionStatus: 'CONNECTED',
  });
  const lg = makeDevice({
    udn: 'uuid:lg-webos',
    friendlyName: '[TV] LG WebOS OLED',
  });
  const duplicateSamsung = makeDevice({
    udn: 'uuid:samsung-7',
    friendlyName: '[TV] Samsung 7 Series (55)',
    connectionStatus: 'DISCOVERED',
  });

  const merged = deduplicateDevices([connected, lg], duplicateSamsung);
  assert.equal(merged.length, 2);
  assert.equal(merged[0].udn, 'uuid:lg-webos');
  assert.equal(merged[1].connectionStatus, 'CONNECTED');
});

test('parseHttpRangeHeader handles full, closed, open-ended, suffix, and invalid ranges', () => {
  assert.deepEqual(parseHttpRangeHeader(null, 1000), { kind: 'FULL_CONTENT' });
  assert.deepEqual(parseHttpRangeHeader('bytes=0-499', 1000), {
    kind: 'PARTIAL_CONTENT',
    start: 0,
    endInclusive: 499,
    contentLength: 500,
  });
  assert.deepEqual(parseHttpRangeHeader('bytes=750-', 1000), {
    kind: 'PARTIAL_CONTENT',
    start: 750,
    endInclusive: 999,
    contentLength: 250,
  });
  assert.deepEqual(parseHttpRangeHeader('bytes=-200', 1000), {
    kind: 'PARTIAL_CONTENT',
    start: 800,
    endInclusive: 999,
    contentLength: 200,
  });
  assert.deepEqual(parseHttpRangeHeader('bytes=1200-1500', 1000), {
    kind: 'UNSATISFIABLE',
  });
  assert.deepEqual(parseHttpRangeHeader('bytes=500-200', 1000), {
    kind: 'UNSATISFIABLE',
  });
});

test('validateMediaForDevice rejects unsupported TVs and unsupported codecs', () => {
  const unsupportedTv = makeDevice({
    friendlyName: 'AirPlay Speaker',
    capabilities: {
      hasAvTransport: false,
      hasRenderingControl: false,
      hasConnectionManager: false,
      supportedMimeTypes: [],
      supportsSeek: false,
      supportsVolumeControl: false,
      supportsMute: false,
      supportsPowerControl: false,
      supportsChannelControl: false,
      supportsDpadNavigation: false,
    },
  });

  const tvCheck = validateMediaForDevice(makeMedia(), unsupportedTv);
  assert.equal(tvCheck.ok, false);
  if (!tvCheck.ok) {
    assert.equal(tvCheck.error.code, 'UNSUPPORTED_TV');
  }

  const samsung = makeDevice();
  const mkvMedia = makeMedia({
    displayName: 'Archive.mkv',
    mimeType: 'video/x-matroska',
  });
  const codecCheck = validateMediaForDevice(mkvMedia, samsung);
  assert.equal(codecCheck.ok, false);
  if (!codecCheck.ok) {
    assert.equal(codecCheck.error.code, 'UNSUPPORTED_MEDIA');
  }
});

test('formatDurationMs and formatFileSize format cleanly', () => {
  assert.equal(formatDurationMs(125_000), '02:05');
  assert.equal(formatDurationMs(3_661_000), '1:01:01');
  assert.equal(formatFileSize(1024 * 1024 * 12.5), '12.5 MB');
});

test('recordRecentDevice and recordCastingHistory track real user activity without duplicates', () => {
  let recent = recordRecentDevice([], {
    udn: 'uuid:tv-a',
    friendlyName: 'Living Room Display',
    manufacturer: 'VendorA',
    modelName: 'ModelA',
    lastConnectedAtMs: 100,
  });
  recent = recordRecentDevice(recent, {
    udn: 'uuid:tv-b',
    friendlyName: 'Study Display',
    lastConnectedAtMs: 200,
  });
  recent = recordRecentDevice(recent, {
    udn: 'uuid:tv-a',
    friendlyName: 'Living Room Display',
    lastConnectedAtMs: 300,
  });
  assert.equal(recent.length, 2);
  assert.equal(recent[0].udn, 'uuid:tv-a');
  assert.equal(recent[0].lastConnectedAtMs, 300);

  let history = recordCastingHistory([], {
    id: 'cast-1',
    mediaDisplayName: 'sample_user_clip.mp4',
    mediaType: 'VIDEO',
    connectedTvName: 'Living Room Display',
    startedAtMs: 500,
    sessionResult: 'ACTIVE',
  });
  history = updateCastingHistoryResult(history, 'cast-1', 'STOPPED');
  assert.equal(history.length, 1);
  assert.equal(history[0].sessionResult, 'STOPPED');
});
