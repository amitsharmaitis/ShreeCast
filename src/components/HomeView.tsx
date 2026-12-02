import React, { useRef } from 'react';
import {
  Cast,
  Film,
  History,
  Image as ImageIcon,
  Music,
  Settings,
  Tv,
  Video,
  ShieldCheck,
} from 'lucide-react';
import {
  type CastDevice,
  type CastingHistoryEntry,
  type MediaItem,
  type RecentDevice,
} from '../lib/dlnaEngine';

interface HomeViewProps {
  connectedDevice: CastDevice | null;
  recentDevices: RecentDevice[];
  castingHistory: CastingHistoryEntry[];
  activeMedia: MediaItem | null;
  onOpenConnect: () => void;
  onOpenSettings: () => void;
  onOpenVideoPicker: () => void;
  onOpenPhotoPicker: () => void;
  onOpenAudioPicker: () => void;
  onOpenCasting: () => void;
  onLocalFilesPicked: (files: FileList, kind: 'VIDEO' | 'PHOTO' | 'AUDIO') => void;
}

export const HomeView: React.FC<HomeViewProps> = ({
  connectedDevice,
  recentDevices,
  castingHistory,
  activeMedia,
  onOpenConnect,
  onOpenSettings,
  onOpenVideoPicker,
  onOpenPhotoPicker,
  onOpenAudioPicker,
  onOpenCasting,
  onLocalFilesPicked,
}) => {
  const videoInputRef = useRef<HTMLInputElement>(null);
  const photoInputRef = useRef<HTMLInputElement>(null);

  const supportsAudio =
    connectedDevice?.capabilities.supportedMimeTypes.some((m) =>
      m.startsWith('audio/')
    ) ?? false;

  return (
    <div className="flex flex-col h-full bg-[#F7F8FC] dark:bg-[#0E1324] text-[#151B35] dark:text-[#F3F6FC]">
      <input
        ref={videoInputRef}
        type="file"
        accept="video/mp4,video/webm,video/quicktime,video/x-matroska"
        className="hidden"
        onChange={(e) => {
          if (e.target.files && e.target.files.length > 0) {
            onLocalFilesPicked(e.target.files, 'VIDEO');
            e.target.value = '';
          }
        }}
      />
      <input
        ref={photoInputRef}
        type="file"
        accept="image/jpeg,image/png,image/webp"
        multiple
        className="hidden"
        onChange={(e) => {
          if (e.target.files && e.target.files.length > 0) {
            onLocalFilesPicked(e.target.files, 'PHOTO');
            e.target.value = '';
          }
        }}
      />

      {/* Header */}
      <header className="flex items-center justify-between px-5 h-14 shrink-0">
        <div className="flex items-center gap-2.5">
          <div
            className={`w-9 h-9 rounded-xl flex items-center justify-center ${
              connectedDevice
                ? 'bg-[#00BFA5]/15 text-[#00BFA5]'
                : 'bg-[#2962FF]/12 text-[#2962FF]'
            }`}
          >
            <Cast className="w-5 h-5" />
          </div>
          <span className="font-display text-xl font-extrabold text-[#2962FF] tracking-tight">
            ShreeCast
          </span>
        </div>

        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={onOpenConnect}
            aria-label="Connect or switch TV"
            className="w-11 h-11 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10 transition-colors"
          >
            <Tv
              className={`w-5 h-5 ${
                connectedDevice ? 'text-[#00BFA5]' : 'text-[#151B35] dark:text-[#F3F6FC]'
              }`}
            />
          </button>
          <button
            type="button"
            onClick={onOpenSettings}
            aria-label="Open Settings"
            className="w-11 h-11 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10 transition-colors"
          >
            <Settings className="w-5 h-5" />
          </button>
        </div>
      </header>

      {/* Scrollable Content */}
      <div className="flex-1 overflow-y-auto px-5 pb-6 space-y-5">
        {/* Connection Status Card */}
        <section className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] shadow-sm p-4 flex items-center justify-between gap-3">
          <div className="flex items-center gap-3 min-w-0">
            <span
              className={`w-3 h-3 rounded-full shrink-0 ${
                connectedDevice ? 'bg-[#00BFA5]' : 'bg-[#737B91]/40'
              }`}
              aria-hidden="true"
            />
            <div className="min-w-0">
              <div className="text-sm font-bold truncate">
                {connectedDevice
                  ? `Connected to ${connectedDevice.friendlyName}`
                  : 'No Device Connected'}
              </div>
              <div className="text-xs text-[#737B91] dark:text-[#9BA5C2] truncate">
                {connectedDevice
                  ? `${connectedDevice.ipAddress} · DLNA Ready`
                  : 'Connect your TV to start casting.'}
              </div>
            </div>
          </div>

          <button
            type="button"
            onClick={onOpenConnect}
            className="shrink-0 min-h-[40px] px-3 rounded-xl border border-[#2962FF]/40 text-[#2962FF] text-xs font-semibold hover:bg-[#2962FF]/8 transition-colors whitespace-nowrap"
          >
            {connectedDevice ? 'Switch' : 'Connect'}
          </button>
        </section>

        {/* Active Casting Banner */}
        {activeMedia && (
          <section className="bg-[#EEF3FF] dark:bg-[#2962FF]/18 rounded-2xl border border-[#2962FF]/25 p-4 flex items-center justify-between gap-3">
            <div className="min-w-0">
              <div className="text-[11px] font-semibold text-[#2962FF]">
                Now Casting
              </div>
              <div className="text-sm font-bold truncate">
                {activeMedia.displayName}
              </div>
            </div>
            <button
              type="button"
              onClick={onOpenCasting}
              className="shrink-0 min-h-[40px] px-4 rounded-xl bg-[#2962FF] text-white text-xs font-semibold"
            >
              Controls
            </button>
          </section>
        )}

        {/* Primary Feature Cards */}
        <section className="grid grid-cols-2 gap-3">
          <button
            type="button"
            onClick={onOpenVideoPicker}
            className="rounded-2xl bg-[#2962FF] hover:bg-[#1E54E8] text-white p-4 text-left flex flex-col justify-between min-h-[108px] shadow-sm transition-colors"
          >
            <Film className="w-6 h-6" />
            <div className="mt-3">
              <div className="text-sm font-bold">Cast Video</div>
              <div className="text-[11px] text-white/85 mt-0.5">
                Local MP4, MKV, MOV
              </div>
            </div>
          </button>

          <button
            type="button"
            onClick={onOpenPhotoPicker}
            className="rounded-2xl bg-[#00BFA5] hover:bg-[#00A892] text-white p-4 text-left flex flex-col justify-between min-h-[108px] shadow-sm transition-colors"
          >
            <ImageIcon className="w-6 h-6" />
            <div className="mt-3">
              <div className="text-sm font-bold">Cast Photo</div>
              <div className="text-[11px] text-white/90 mt-0.5">
                Single or Slideshow
              </div>
            </div>
          </button>
        </section>

        {/* Cast File Media Grid */}
        <section className="space-y-3">
          <div>
            <h2 className="text-base font-bold">Cast File Media</h2>
            <p className="text-xs text-[#737B91] dark:text-[#9BA5C2]">
              Deliver your best moments directly over local WiFi.
            </p>
          </div>

          <div className="grid grid-cols-3 gap-3">
            <button
              type="button"
              onClick={onOpenVideoPicker}
              className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] py-4 px-2 flex flex-col items-center gap-2.5 hover:border-[#2962FF]/40 transition-colors min-h-[100px]"
            >
              <div className="w-11 h-11 rounded-xl bg-[#2962FF]/12 text-[#2962FF] flex items-center justify-center">
                <Video className="w-5 h-5" />
              </div>
              <span className="text-xs font-semibold">Video</span>
            </button>

            <button
              type="button"
              onClick={onOpenAudioPicker}
              disabled={!supportsAudio}
              title={
                connectedDevice && !supportsAudio
                  ? 'Connected TV did not advertise audio MIME support'
                  : 'Connect a compatible audio TV to enable Audio'
              }
              className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] py-4 px-2 flex flex-col items-center gap-2.5 hover:border-[#2962FF]/40 disabled:opacity-45 transition-colors min-h-[100px]"
            >
              <div className="w-11 h-11 rounded-xl bg-[#1A237E]/12 text-[#1A237E] dark:text-[#9BA5C2] flex items-center justify-center">
                <Music className="w-5 h-5" />
              </div>
              <span className="text-xs font-semibold">Audio</span>
            </button>

            <button
              type="button"
              onClick={onOpenPhotoPicker}
              className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] py-4 px-2 flex flex-col items-center gap-2.5 hover:border-[#00BFA5]/50 transition-colors min-h-[100px]"
            >
              <div className="w-11 h-11 rounded-xl bg-[#00BFA5]/14 text-[#00BFA5] flex items-center justify-center">
                <ImageIcon className="w-5 h-5" />
              </div>
              <span className="text-xs font-semibold">Photo</span>
            </button>
          </div>
        </section>

        {/* Recent Devices Card */}
        <section className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] p-4 space-y-2">
          <h2 className="text-sm font-bold">Recent Devices</h2>
          {recentDevices.length === 0 ? (
            <div className="space-y-0.5">
              <p className="text-xs font-semibold">No recent devices</p>
              <p className="text-xs text-[#737B91] dark:text-[#9BA5C2]">
                Your previously connected TVs will appear here.
              </p>
            </div>
          ) : (
            <div className="divide-y divide-[#E7EAF2]/60 dark:divide-[#27314F]">
              {recentDevices.map((recent) => (
                <button
                  key={recent.udn}
                  type="button"
                  onClick={onOpenConnect}
                  className="w-full py-2.5 flex items-center gap-3 text-left hover:bg-[#F7F8FC] dark:hover:bg-white/5 rounded-lg px-1 transition-colors"
                >
                  <Tv className="w-4 h-4 text-[#2962FF] shrink-0" />
                  <div className="min-w-0 flex-1">
                    <div className="text-xs font-semibold truncate">
                      {recent.friendlyName}
                    </div>
                    <div className="text-[11px] text-[#737B91] dark:text-[#9BA5C2] truncate">
                      {[recent.manufacturer, recent.modelName]
                        .filter(Boolean)
                        .join(' · ') ||
                        new Date(recent.lastConnectedAtMs).toLocaleDateString()}
                    </div>
                  </div>
                </button>
              ))}
            </div>
          )}
        </section>

        {/* Casting History Card */}
        <section className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] p-4 space-y-2">
          <h2 className="text-sm font-bold">Casting History</h2>
          {castingHistory.length === 0 ? (
            <p className="text-xs text-[#737B91] dark:text-[#9BA5C2]">
              No casting history yet.
            </p>
          ) : (
            <div className="divide-y divide-[#E7EAF2]/60 dark:divide-[#27314F]">
              {castingHistory.slice(0, 5).map((entry) => (
                <div
                  key={entry.id}
                  className="py-2 flex items-center gap-3 text-left"
                >
                  <History className="w-4 h-4 text-[#00BFA5] shrink-0" />
                  <div className="min-w-0 flex-1">
                    <div className="text-xs font-semibold truncate">
                      {entry.mediaDisplayName}
                    </div>
                    <div className="text-[11px] text-[#737B91] dark:text-[#9BA5C2] truncate">
                      {entry.mediaType} · {entry.connectedTvName} · {entry.sessionResult}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>

        {/* Privacy Note */}
        <section className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] p-4 flex items-start gap-3">
          <ShieldCheck className="w-5 h-5 text-[#00BFA5] shrink-0 mt-0.5" />
          <div>
            <h3 className="text-sm font-semibold">Local WiFi Only · No Cloud</h3>
            <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] mt-1 leading-relaxed">
              Media streams straight from your device over your local WiFi
              network. No accounts, no analytics, and no demo data.
            </p>
          </div>
        </section>
      </div>
    </div>
  );
};
