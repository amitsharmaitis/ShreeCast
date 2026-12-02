import React, { useState } from 'react';
import {
  ArrowLeft,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  FastForward,
  Home,
  Minus,
  Pause,
  Play,
  Plus,
  Power,
  Rewind,
  Square,
  Tv,
  Volume2,
  VolumeX,
} from 'lucide-react';
import { type CastDevice, type PlaybackState } from '../lib/dlnaEngine';

interface RemoteViewProps {
  connectedDevice: CastDevice | null;
  hasActiveCast: boolean;
  playback: PlaybackState;
  onBack: () => void;
  onOpenConnect: () => void;
  onTogglePlayPause: () => void;
  onSeekRelative: (deltaMs: number) => void;
  onStop: () => void;
  onVolumeStep: (delta: number) => void;
  onToggleMute: () => void;
}

export const RemoteView: React.FC<RemoteViewProps> = ({
  connectedDevice,
  hasActiveCast,
  playback,
  onBack,
  onOpenConnect,
  onTogglePlayPause,
  onSeekRelative,
  onStop,
  onVolumeStep,
  onToggleMute,
}) => {
  const [notice, setNotice] = useState<string | null>(null);

  const canVolume = Boolean(
    connectedDevice &&
      connectedDevice.capabilities.supportsVolumeControl &&
      playback.volumePercent !== null
  );
  const canPower = Boolean(
    connectedDevice && connectedDevice.capabilities.supportsPowerControl
  );
  const canChannel = Boolean(
    connectedDevice && connectedDevice.capabilities.supportsChannelControl
  );
  const canDpad = Boolean(
    connectedDevice && connectedDevice.capabilities.supportsDpadNavigation
  );
  const isPlaying = playback.transportState === 'PLAYING';

  const explainUnsupported = (reason: string) => {
    setNotice(reason);
  };

  return (
    <div className="flex flex-col h-full bg-[#F7F8FC] dark:bg-[#0E1324] text-[#151B35] dark:text-[#F3F6FC]">
      {/* Top Bar */}
      <div className="flex items-center justify-between px-4 h-14 shrink-0">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back to Home"
          className="w-11 h-11 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10"
        >
          <ArrowLeft className="w-5 h-5" />
        </button>

        <div className="text-center min-w-0">
          <h1 className="text-base font-bold">Remote</h1>
          <div
            className={`text-[11px] font-medium truncate ${
              connectedDevice
                ? 'text-[#00BFA5]'
                : 'text-[#737B91] dark:text-[#9BA5C2]'
            }`}
          >
            {connectedDevice?.friendlyName ?? 'Not Connected'}
          </div>
        </div>

        <button
          type="button"
          onClick={onOpenConnect}
          aria-label="Switch connected TV"
          className="w-11 h-11 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10"
        >
          <Tv
            className={`w-5 h-5 ${
              connectedDevice ? 'text-[#00BFA5]' : 'text-[#737B91]'
            }`}
          />
        </button>
      </div>

      {/* Scrollable Remote Surface */}
      <div className="flex-1 overflow-y-auto px-5 pb-6 space-y-4">
        {notice && (
          <div
            role="status"
            className="rounded-xl bg-[#EEF3FF] dark:bg-[#2962FF]/20 border border-[#2962FF]/30 px-3.5 py-2.5 text-xs text-[#1A237E] dark:text-[#F3F6FC]"
          >
            {notice}
          </div>
        )}

        {/* Top Utility Row: Home & Power */}
        <div className="flex items-center justify-between gap-3">
          <button
            type="button"
            onClick={onBack}
            aria-label="Home screen"
            className="w-12 h-12 rounded-2xl bg-white dark:bg-[#161D35] border border-[#E7EAF2] dark:border-[#27314F] flex items-center justify-center shadow-sm"
          >
            <Home className="w-5 h-5" />
          </button>

          <span className="text-xs text-[#737B91] dark:text-[#9BA5C2] text-center">
            {!connectedDevice
              ? 'Connect a compatible TV to use Remote'
              : hasActiveCast
                ? 'DLNA Playback Controls Active'
                : 'Cast media to unlock Play/Pause/Seek'}
          </span>

          <button
            type="button"
            onClick={() => {
              if (!canPower) {
                explainUnsupported(
                  'TV Power Off is not exposed by the standard DLNA/UPnP MediaRenderer specification.'
                );
              }
            }}
            aria-label="TV Power (not supported over DLNA)"
            className="w-12 h-12 rounded-2xl bg-white dark:bg-[#161D35] border border-[#E7EAF2] dark:border-[#27314F] flex items-center justify-center shadow-sm opacity-50"
          >
            <Power className="w-5 h-5 text-[#E53935]" />
          </button>
        </div>

        {/* Playback Control Strip */}
        <div className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] p-3 grid grid-cols-4 gap-2 shadow-sm">
          <button
            type="button"
            onClick={() => {
              if (!hasActiveCast || !playback.canSeek) {
                explainUnsupported('Start casting a video to rewind.');
                return;
              }
              onSeekRelative(-10_000);
            }}
            aria-label="Rewind 10 seconds"
            className={`h-12 rounded-xl flex items-center justify-center bg-[#F7F8FC] dark:bg-[#0E1324] ${
              hasActiveCast && playback.canSeek ? 'text-[#151B35] dark:text-white' : 'opacity-45'
            }`}
          >
            <Rewind className="w-5 h-5" />
          </button>

          <button
            type="button"
            onClick={() => {
              if (!hasActiveCast) {
                explainUnsupported('Start casting media first to toggle Play/Pause.');
                return;
              }
              onTogglePlayPause();
            }}
            aria-label={isPlaying ? 'Pause' : 'Play'}
            className={`h-12 rounded-xl flex items-center justify-center bg-[#2962FF] text-white ${
              hasActiveCast ? '' : 'opacity-45'
            }`}
          >
            {isPlaying ? <Pause className="w-5 h-5" /> : <Play className="w-5 h-5" />}
          </button>

          <button
            type="button"
            onClick={() => {
              if (!hasActiveCast || !playback.canSeek) {
                explainUnsupported('Start casting a video to fast forward.');
                return;
              }
              onSeekRelative(10_000);
            }}
            aria-label="Fast forward 10 seconds"
            className={`h-12 rounded-xl flex items-center justify-center bg-[#F7F8FC] dark:bg-[#0E1324] ${
              hasActiveCast && playback.canSeek ? 'text-[#151B35] dark:text-white' : 'opacity-45'
            }`}
          >
            <FastForward className="w-5 h-5" />
          </button>

          <button
            type="button"
            onClick={() => {
              if (!hasActiveCast) {
                explainUnsupported('No active media cast session to stop.');
                return;
              }
              onStop();
            }}
            aria-label="Stop casting"
            className={`h-12 rounded-xl flex items-center justify-center bg-[#F7F8FC] dark:bg-[#0E1324] ${
              hasActiveCast ? 'text-[#E53935]' : 'opacity-45'
            }`}
          >
            <Square className="w-4 h-4 fill-current" />
          </button>
        </div>

        {/* Channel / Mute / Volume Rockers matching Reference Screen 3 */}
        <div className="grid grid-cols-3 gap-3 items-center">
          {/* Channel Rocker (Honestly disabled for DLNA) */}
          <div
            className={`bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] py-2 flex flex-col items-center justify-between h-36 ${
              canChannel ? '' : 'opacity-50'
            }`}
          >
            <button
              type="button"
              onClick={() =>
                explainUnsupported(
                  'Channel switching requires a TV tuner API and is unsupported via DLNA.'
                )
              }
              aria-label="Channel Up (unsupported via DLNA)"
              className="w-11 h-11 flex items-center justify-center"
            >
              <ChevronUp className="w-5 h-5" />
            </button>
            <span className="text-xs font-bold text-[#737B91]">CH</span>
            <button
              type="button"
              onClick={() =>
                explainUnsupported(
                  'Channel switching requires a TV tuner API and is unsupported via DLNA.'
                )
              }
              aria-label="Channel Down (unsupported via DLNA)"
              className="w-11 h-11 flex items-center justify-center"
            >
              <ChevronDown className="w-5 h-5" />
            </button>
          </div>

          {/* Center Mute */}
          <div className="flex flex-col items-center gap-2">
            <button
              type="button"
              onClick={() => {
                if (!canVolume) {
                  explainUnsupported(
                    'Connect to a TV exposing DLNA RenderingControl to mute.'
                  );
                  return;
                }
                onToggleMute();
              }}
              aria-label={playback.isMuted ? 'Unmute' : 'Mute'}
              className={`w-14 h-14 rounded-2xl bg-white dark:bg-[#161D35] border border-[#E7EAF2] dark:border-[#27314F] flex items-center justify-center shadow-sm ${
                canVolume ? '' : 'opacity-50'
              }`}
            >
              {playback.isMuted ? (
                <VolumeX className="w-5 h-5 text-[#E53935]" />
              ) : (
                <Volume2 className="w-5 h-5 text-[#2962FF]" />
              )}
            </button>
            <span className="text-xs text-[#737B91] dark:text-[#9BA5C2]">
              {playback.isMuted ? 'Muted' : 'Mute'}
            </span>
          </div>

          {/* Volume Rocker (Live DLNA RenderingControl) */}
          <div
            className={`bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] py-2 flex flex-col items-center justify-between h-36 ${
              canVolume ? '' : 'opacity-50'
            }`}
          >
            <button
              type="button"
              onClick={() => {
                if (!canVolume) {
                  explainUnsupported(
                    'Volume requires a TV exposing DLNA RenderingControl.'
                  );
                  return;
                }
                onVolumeStep(5);
              }}
              aria-label="Volume Up"
              className="w-11 h-11 flex items-center justify-center hover:text-[#2962FF]"
            >
              <Plus className="w-5 h-5" />
            </button>
            <span className="text-xs font-bold tabular-nums">
              {playback.volumePercent !== null ? `${playback.volumePercent}%` : '--%'}
            </span>
            <button
              type="button"
              onClick={() => {
                if (!canVolume) {
                  explainUnsupported(
                    'Volume requires a TV exposing DLNA RenderingControl.'
                  );
                  return;
                }
                onVolumeStep(-5);
              }}
              aria-label="Volume Down"
              className="w-11 h-11 flex items-center justify-center hover:text-[#2962FF]"
            >
              <Minus className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Circular D-Pad */}
        <div className="flex justify-center pt-1">
          <div
            className={`w-48 h-48 rounded-full bg-white dark:bg-[#161D35] border border-[#E7EAF2] dark:border-[#27314F] shadow-sm relative flex items-center justify-center ${
              canDpad ? '' : 'opacity-65'
            }`}
          >
            <button
              type="button"
              onClick={() =>
                explainUnsupported(
                  'Directional TV menu navigation requires proprietary vendor protocols not present in DLNA.'
                )
              }
              aria-label="Navigate Up (unsupported over DLNA)"
              className="absolute top-2 left-1/2 -translate-x-1/2 w-11 h-11 flex items-center justify-center"
            >
              <ChevronUp className="w-5 h-5" />
            </button>
            <button
              type="button"
              onClick={() =>
                explainUnsupported(
                  'Directional TV menu navigation requires proprietary vendor protocols not present in DLNA.'
                )
              }
              aria-label="Navigate Down (unsupported over DLNA)"
              className="absolute bottom-2 left-1/2 -translate-x-1/2 w-11 h-11 flex items-center justify-center"
            >
              <ChevronDown className="w-5 h-5" />
            </button>
            <button
              type="button"
              onClick={() =>
                explainUnsupported(
                  'Directional TV menu navigation requires proprietary vendor protocols not present in DLNA.'
                )
              }
              aria-label="Navigate Left (unsupported over DLNA)"
              className="absolute left-2 top-1/2 -translate-y-1/2 w-11 h-11 flex items-center justify-center"
            >
              <ChevronLeft className="w-5 h-5" />
            </button>
            <button
              type="button"
              onClick={() =>
                explainUnsupported(
                  'Directional TV menu navigation requires proprietary vendor protocols not present in DLNA.'
                )
              }
              aria-label="Navigate Right (unsupported over DLNA)"
              className="absolute right-2 top-1/2 -translate-y-1/2 w-11 h-11 flex items-center justify-center"
            >
              <ChevronRight className="w-5 h-5" />
            </button>

            <button
              type="button"
              onClick={() => {
                if (hasActiveCast) {
                  onTogglePlayPause();
                } else {
                  explainUnsupported(
                    'Menu OK requires proprietary TV remote protocol; cast media to use Play/Pause.'
                  );
                }
              }}
              className="w-16 h-16 rounded-full bg-[#F7F8FC] dark:bg-[#0E1324] border border-[#E7EAF2] dark:border-[#27314F] text-sm font-bold flex items-center justify-center"
            >
              OK
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
