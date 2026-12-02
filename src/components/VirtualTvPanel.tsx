import React, { useState } from 'react';
import {
  Code2,
  FolderGit2,
  Play,
  Server,
  Tv,
  Volume2,
  VolumeX,
  Wifi,
  WifiOff,
} from 'lucide-react';
import {
  formatDurationMs,
  type AppConnectionPhase,
  type CastDevice,
  type MediaItem,
  type PlaybackState,
} from '../lib/dlnaEngine';
import { ANDROID_PROJECT_TREE } from '../lib/androidProjectIndex';

export interface ProtocolLogEntry {
  id: string;
  timestamp: string;
  direction: 'PHONE → TV' | 'TV → PHONE' | 'HTTP LAN' | 'RUNTIME';
  summary: string;
}

interface VirtualTvPanelProps {
  connectedDevice: CastDevice | null;
  connectionPhase: AppConnectionPhase;
  activeMedia: MediaItem | null;
  mediaUrl: string | null;
  playback: PlaybackState;
  isWifiConnected: boolean;
  protocolLogs: ProtocolLogEntry[];
}

export const VirtualTvPanel: React.FC<VirtualTvPanelProps> = ({
  connectedDevice,
  connectionPhase,
  activeMedia,
  mediaUrl,
  playback,
  isWifiConnected,
  protocolLogs,
}) => {
  const [rightTab, setRightTab] = useState<'tv' | 'android'>('tv');

  const isPlaying = playback.transportState === 'PLAYING';
  const duration = Math.max(
    1000,
    playback.durationMs || activeMedia?.durationMs || 1000
  );
  const progressPct = Math.min(100, (playback.positionMs / duration) * 100);

  return (
    <div className="flex flex-col h-full bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] shadow-sm overflow-hidden">
      {/* Segmented Switcher */}
      <div className="flex items-center justify-between px-5 py-3.5 border-b border-[#E7EAF2] dark:border-[#27314F]">
        <div className="flex items-center gap-1 p-1 rounded-xl bg-[#F7F8FC] dark:bg-[#0E1324]">
          <button
            type="button"
            onClick={() => setRightTab('tv')}
            className={`px-3.5 py-2 rounded-lg text-xs font-semibold flex items-center gap-2 transition-colors whitespace-nowrap ${
              rightTab === 'tv'
                ? 'bg-white dark:bg-[#161D35] text-[#151B35] dark:text-white shadow-sm'
                : 'text-[#737B91] dark:text-[#9BA5C2]'
            }`}
          >
            <Tv className="w-4 h-4 text-[#2962FF]" />
            DLNA Session & Renderer
          </button>
          <button
            type="button"
            onClick={() => setRightTab('android')}
            className={`px-3.5 py-2 rounded-lg text-xs font-semibold flex items-center gap-2 transition-colors whitespace-nowrap ${
              rightTab === 'android'
                ? 'bg-white dark:bg-[#161D35] text-[#151B35] dark:text-white shadow-sm'
                : 'text-[#737B91] dark:text-[#9BA5C2]'
            }`}
          >
            <FolderGit2 className="w-4 h-4 text-[#00BFA5]" />
            Android Project Structure
          </button>
        </div>

        <span className="text-xs text-[#737B91] dark:text-[#9BA5C2] tabular-nums hidden sm:inline">
          {connectedDevice ? `${connectionPhase} · ${connectedDevice.ipAddress}` : connectionPhase}
        </span>
      </div>

      {rightTab === 'tv' ? (
        <div className="flex-1 overflow-y-auto p-5 space-y-5">
          {/* Renderer Preview Screen */}
          <div className="rounded-2xl bg-[#0D1226] text-white overflow-hidden border border-[#27314F] shadow-md">
            <div className="flex items-center justify-between px-4 py-2.5 border-b border-white/10 text-xs">
              <div className="flex items-center gap-2 min-w-0">
                <span
                  className={`w-2 h-2 rounded-full ${
                    activeMedia
                      ? 'bg-[#00BFA5]'
                      : connectedDevice
                        ? 'bg-[#2962FF]'
                        : 'bg-white/30'
                  }`}
                />
                <span className="font-semibold truncate">
                  {connectedDevice
                    ? connectedDevice.friendlyName
                    : 'Not Connected'}
                </span>
              </div>
              <div className="flex items-center gap-2 text-white/75 tabular-nums shrink-0">
                {playback.isMuted ? (
                  <VolumeX className="w-3.5 h-3.5 text-[#E53935]" />
                ) : (
                  <Volume2 className="w-3.5 h-3.5" />
                )}
                <span>
                  {playback.isMuted
                    ? 'Muted'
                    : playback.volumePercent !== null
                      ? `${playback.volumePercent}%`
                      : '--%'}
                </span>
              </div>
            </div>

            <div className="aspect-[16/8.4] max-h-[340px] w-full relative flex items-center justify-center bg-[#090D1C]">
              {activeMedia ? (
                <>
                  {activeMedia.mediaType === 'PHOTO' && activeMedia.objectUrl ? (
                    <img
                      src={activeMedia.objectUrl}
                      alt={activeMedia.displayName}
                      className="w-full h-full object-contain"
                    />
                  ) : activeMedia.mediaType === 'VIDEO' && activeMedia.objectUrl ? (
                    <video
                      src={activeMedia.objectUrl}
                      autoPlay={isPlaying}
                      muted={playback.isMuted}
                      controls={false}
                      className="w-full h-full object-contain"
                    />
                  ) : (
                    <div className="flex flex-col items-center justify-center text-center px-6">
                      <div
                        className={`w-16 h-16 rounded-full flex items-center justify-center mb-3 ${
                          isPlaying
                            ? 'bg-[#00BFA5]/20 text-[#00BFA5]'
                            : 'bg-white/10 text-white/70'
                        }`}
                      >
                        <Play className="w-7 h-7" />
                      </div>
                      <p className="text-base font-bold">
                        {activeMedia.displayName}
                      </p>
                      <p className="text-xs text-white/65 mt-1">
                        Renderer state: {playback.transportState}
                      </p>
                    </div>
                  )}

                  <div className="absolute inset-x-0 bottom-0 bg-gradient-to-t from-black/80 via-black/40 to-transparent p-4">
                    <div className="flex items-center justify-between text-xs mb-1.5">
                      <span className="font-semibold truncate pr-3">
                        {activeMedia.displayName}
                      </span>
                      {activeMedia.mediaType !== 'PHOTO' && playback.durationMs > 0 && (
                        <span className="tabular-nums text-white/80 shrink-0">
                          {formatDurationMs(playback.positionMs)} /{' '}
                          {formatDurationMs(duration)}
                        </span>
                      )}
                    </div>
                    {activeMedia.mediaType !== 'PHOTO' && playback.durationMs > 0 && (
                      <div className="h-1.5 w-full rounded-full bg-white/20 overflow-hidden">
                        <div
                          className="h-full bg-[#00BFA5] transition-all duration-300"
                          style={{ width: `${progressPct}%` }}
                        />
                      </div>
                    )}
                  </div>
                </>
              ) : (
                <div className="text-center px-6">
                  <Tv className="w-10 h-10 text-white/30 mx-auto mb-2.5" />
                  <p className="text-sm font-semibold text-white/85">
                    {connectedDevice
                      ? 'DLNA MediaRenderer Connected'
                      : 'No Device Connected'}
                  </p>
                  <p className="text-xs text-white/55 mt-1">
                    {connectedDevice
                      ? 'Select a local video or photo to start casting.'
                      : 'Connect your TV to start casting.'}
                  </p>
                </div>
              )}
            </div>
          </div>

          {/* Live Runtime Status */}
          <div className="pt-4 border-t border-[#E7EAF2] dark:border-[#27314F] flex items-center justify-between gap-3">
            <div className="flex items-center gap-2 text-xs font-semibold">
              {isWifiConnected ? (
                <Wifi className="w-4 h-4 text-[#00BFA5]" />
              ) : (
                <WifiOff className="w-4 h-4 text-[#E53935]" />
              )}
              <span>{isWifiConnected ? 'Network Online' : 'Network Offline'}</span>
            </div>
            <span className="text-xs text-[#737B91] dark:text-[#9BA5C2]">
              State: <strong className="text-[#151B35] dark:text-white">{connectionPhase}</strong>
            </span>
          </div>

          {/* Real Runtime Protocol & Session Log */}
          <div className="pt-4 border-t border-[#E7EAF2] dark:border-[#27314F] space-y-2.5">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Server className="w-4 h-4 text-[#2962FF]" />
                <h3 className="text-xs font-bold">Session Event Log</h3>
              </div>
              {mediaUrl && (
                <span className="text-[11px] font-mono text-[#00BFA5] truncate max-w-[220px]">
                  Local Stream Bound
                </span>
              )}
            </div>

            <div className="space-y-1.5 max-h-40 overflow-y-auto font-mono text-[11px]">
              {protocolLogs.length === 0 ? (
                <p className="text-[#737B91] dark:text-[#9BA5C2]">
                  No session activity yet. Events appear when you scan for TVs or open local media files.
                </p>
              ) : (
                protocolLogs.map((entry) => (
                  <div
                    key={entry.id}
                    className="flex items-start gap-2 py-1 border-b border-[#E7EAF2]/60 dark:border-[#27314F]/60 last:border-b-0"
                  >
                    <span className="text-[#737B91] shrink-0 tabular-nums">
                      {entry.timestamp}
                    </span>
                    <span className="text-[#2962FF] font-semibold shrink-0">
                      {entry.direction}
                    </span>
                    <span className="text-[#151B35] dark:text-[#F3F6FC] break-all">
                      {entry.summary}
                    </span>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      ) : (
        <div className="flex-1 overflow-y-auto p-5 space-y-4">
          <div>
            <h2 className="text-base font-bold">
              Native Android Studio Project Ready
            </h2>
            <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] mt-1 leading-relaxed">
              Complete Kotlin + Jetpack Compose + Material 3 + jUPnP 3.0.3 +
              RFC 7233 HTTP Range Media Server source files are in the
              repository root (<code className="font-mono">app/</code>,{' '}
              <code className="font-mono">gradle/libs.versions.toml</code>,{' '}
              <code className="font-mono">README.md</code>).
            </p>
          </div>

          <div className="rounded-xl bg-[#0E1324] text-[#F3F6FC] p-3.5 font-mono text-xs space-y-1">
            <div className="text-[#00BFA5]"># Build & Test in Android Studio / CLI</div>
            <div>./gradlew testDebugUnitTest</div>
            <div>./gradlew assembleDebug</div>
          </div>

          <div className="divide-y divide-[#E7EAF2] dark:divide-[#27314F] border border-[#E7EAF2] dark:border-[#27314F] rounded-2xl overflow-hidden">
            {ANDROID_PROJECT_TREE.map((node) => (
              <div key={node.path} className="p-3.5 space-y-1">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-[#2962FF]">
                    {node.layer}
                  </span>
                  <Code2 className="w-3.5 h-3.5 text-[#737B91]" />
                </div>
                <div className="text-xs font-mono truncate">{node.path}</div>
                <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] leading-relaxed">
                  {node.summary}
                </p>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};
