import React from 'react';
import {
  ArrowLeft,
  Film,
  Pause,
  Play,
  SkipBack,
  SkipForward,
  Volume2,
  VolumeX,
} from 'lucide-react';
import {
  formatDurationMs,
  type CastDevice,
  type MediaItem,
  type PlaybackState,
} from '../lib/dlnaEngine';

interface CastingViewProps {
  device: CastDevice;
  playlist: MediaItem[];
  currentIndex: number;
  playback: PlaybackState;
  mediaUrl: string;
  onBack: () => void;
  onTogglePlayPause: () => void;
  onSeek: (positionMs: number) => void;
  onVolumeChange: (volume: number) => void;
  onToggleMute: () => void;
  onPrevious: () => void;
  onNext: () => void;
  onStopCasting: () => void;
}

export const CastingView: React.FC<CastingViewProps> = ({
  device,
  playlist,
  currentIndex,
  playback,
  mediaUrl,
  onBack,
  onTogglePlayPause,
  onSeek,
  onVolumeChange,
  onToggleMute,
  onPrevious,
  onNext,
  onStopCasting,
}) => {
  const media = playlist[currentIndex];
  if (!media) return null;

  const isPlaying = playback.transportState === 'PLAYING';
  const duration = Math.max(1000, playback.durationMs || media.durationMs || 60_000);

  return (
    <div className="flex flex-col h-full bg-[#F7F8FC] dark:bg-[#0E1324] text-[#151B35] dark:text-[#F3F6FC]">
      <div className="flex items-center gap-3 px-4 h-14 shrink-0 border-b border-[#E7EAF2] dark:border-[#27314F]">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back"
          className="w-11 h-11 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10"
        >
          <ArrowLeft className="w-5 h-5" />
        </button>
        <div className="min-w-0 flex-1">
          <div className="text-sm font-bold">Now Casting</div>
          <div className="text-xs text-[#00BFA5] font-medium truncate">
            {device.friendlyName}
          </div>
        </div>
      </div>

      <div className="flex-1 overflow-y-auto px-5 py-4 space-y-4">
        {/* Media Preview */}
        <div className="rounded-2xl overflow-hidden bg-[#151B35] aspect-[16/10] relative flex items-center justify-center border border-[#E7EAF2] dark:border-[#27314F]">
          {media.mediaType === 'PHOTO' && media.objectUrl ? (
            <img
              src={media.objectUrl}
              alt={media.displayName}
              className="w-full h-full object-cover"
            />
          ) : media.mediaType === 'VIDEO' && media.objectUrl ? (
            <video
              src={media.objectUrl}
              muted
              playsInline
              className="w-full h-full object-cover opacity-85"
            />
          ) : (
            <div className="flex flex-col items-center gap-2 text-white/80">
              <Film className="w-10 h-10 text-[#00BFA5]" />
              <span className="text-xs font-medium">Streaming to TV</span>
            </div>
          )}
        </div>

        <div>
          <h2 className="text-base font-bold truncate">{media.displayName}</h2>
          <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] mt-0.5 truncate">
            {media.mimeType} · {playback.transportState}
          </p>
          <p className="text-[11px] font-mono text-[#737B91] dark:text-[#9BA5C2] mt-1 truncate">
            {mediaUrl}
          </p>
        </div>

        {/* Seek Bar for Video/Audio */}
        {media.mediaType !== 'PHOTO' && (
          <div className="space-y-1.5">
            <label htmlFor="cast-seek-slider" className="sr-only">
              Playback position
            </label>
            <input
              id="cast-seek-slider"
              type="range"
              min={0}
              max={duration}
              value={Math.min(playback.positionMs, duration)}
              onChange={(e) => onSeek(Number(e.target.value))}
              disabled={!playback.canSeek}
              className="w-full accent-[#2962FF]"
            />
            <div className="flex justify-between text-xs text-[#737B91] dark:text-[#9BA5C2] tabular-nums">
              <span>{formatDurationMs(playback.positionMs)}</span>
              <span>{formatDurationMs(duration)}</span>
            </div>
          </div>
        )}

        {/* Transport Controls */}
        <div className="flex items-center justify-center gap-5 py-1">
          {playlist.length > 1 && (
            <button
              type="button"
              onClick={onPrevious}
              disabled={currentIndex === 0}
              aria-label="Previous media"
              className="w-11 h-11 rounded-xl flex items-center justify-center bg-white dark:bg-[#161D35] border border-[#E7EAF2] dark:border-[#27314F] disabled:opacity-40"
            >
              <SkipBack className="w-5 h-5" />
            </button>
          )}

          <button
            type="button"
            onClick={onTogglePlayPause}
            aria-label={isPlaying ? 'Pause' : 'Play'}
            className="w-14 h-14 rounded-full bg-[#2962FF] hover:bg-[#1E54E8] text-white flex items-center justify-center shadow-md transition-colors"
          >
            {isPlaying ? (
              <Pause className="w-6 h-6" />
            ) : (
              <Play className="w-6 h-6 ml-0.5" />
            )}
          </button>

          {playlist.length > 1 && (
            <button
              type="button"
              onClick={onNext}
              disabled={currentIndex >= playlist.length - 1}
              aria-label="Next media"
              className="w-11 h-11 rounded-xl flex items-center justify-center bg-white dark:bg-[#161D35] border border-[#E7EAF2] dark:border-[#27314F] disabled:opacity-40"
            >
              <SkipForward className="w-5 h-5" />
            </button>
          )}
        </div>

        {/* RenderingControl Volume Card */}
        {playback.canControlVolume && playback.volumePercent !== null && (
          <div className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] px-3.5 py-2.5 flex items-center gap-3">
            <button
              type="button"
              onClick={onToggleMute}
              aria-label={playback.isMuted ? 'Unmute TV' : 'Mute TV'}
              className="w-10 h-10 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10"
            >
              {playback.isMuted ? (
                <VolumeX className="w-5 h-5 text-[#E53935]" />
              ) : (
                <Volume2 className="w-5 h-5 text-[#2962FF]" />
              )}
            </button>
            <label htmlFor="cast-volume-slider" className="sr-only">
              TV Volume
            </label>
            <input
              id="cast-volume-slider"
              type="range"
              min={0}
              max={100}
              value={playback.volumePercent}
              onChange={(e) => onVolumeChange(Number(e.target.value))}
              className="flex-1 accent-[#2962FF]"
            />
            <span className="text-xs font-semibold tabular-nums w-9 text-right">
              {playback.volumePercent}%
            </span>
          </div>
        )}
      </div>

      <div className="px-5 pt-2 pb-5 shrink-0">
        <button
          type="button"
          onClick={onStopCasting}
          className="w-full h-[50px] rounded-[14px] bg-[#E53935] hover:bg-[#D32F2F] text-white text-sm font-semibold transition-colors"
        >
          Stop Casting
        </button>
      </div>
    </div>
  );
};
