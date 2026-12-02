import React, { useRef } from 'react';
import { ArrowLeft, Film, FolderOpen, Image as ImageIcon, Music, Play } from 'lucide-react';
import {
  formatDurationMs,
  formatFileSize,
  type MediaItem,
  type MediaType,
} from '../lib/dlnaEngine';

interface MediaPickerViewProps {
  mediaType: MediaType;
  items: MediaItem[];
  hasConnectedDevice: boolean;
  onBack: () => void;
  onSelectItemToCast: (items: MediaItem[], startIndex: number) => void;
  onLocalFilesAdded: (files: FileList, kind: MediaType) => void;
}

export const MediaPickerView: React.FC<MediaPickerViewProps> = ({
  mediaType,
  items,
  hasConnectedDevice,
  onBack,
  onSelectItemToCast,
  onLocalFilesAdded,
}) => {
  const fileInputRef = useRef<HTMLInputElement>(null);

  const accept =
    mediaType === 'VIDEO'
      ? 'video/mp4,video/webm,video/quicktime,video/x-matroska,video/x-msvideo'
      : mediaType === 'PHOTO'
        ? 'image/jpeg,image/png,image/webp'
        : 'audio/mpeg,audio/mp4,audio/wav';

  const title =
    mediaType === 'VIDEO'
      ? 'Select Video'
      : mediaType === 'PHOTO'
        ? 'Select Photos'
        : 'Select Audio';

  return (
    <div className="flex flex-col h-full bg-[#F7F8FC] dark:bg-[#0E1324] text-[#151B35] dark:text-[#F3F6FC]">
      <input
        ref={fileInputRef}
        type="file"
        accept={accept}
        multiple={mediaType === 'PHOTO'}
        className="hidden"
        onChange={(e) => {
          if (e.target.files && e.target.files.length > 0) {
            onLocalFilesAdded(e.target.files, mediaType);
            e.target.value = '';
          }
        }}
      />

      <div className="flex items-center justify-between px-4 h-14 shrink-0 border-b border-[#E7EAF2] dark:border-[#27314F]">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back to Home"
          className="w-11 h-11 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10"
        >
          <ArrowLeft className="w-5 h-5" />
        </button>
        <h1 className="text-base font-bold">{title}</h1>
        <button
          type="button"
          onClick={() => fileInputRef.current?.click()}
          aria-label="Pick local file from device"
          className="h-10 px-3 rounded-xl text-xs font-semibold text-[#2962FF] hover:bg-[#2962FF]/10 flex items-center gap-1.5 whitespace-nowrap"
        >
          <FolderOpen className="w-4 h-4" />
          Browse
        </button>
      </div>

      <div className="flex-1 overflow-y-auto px-5 py-4 space-y-3">
        {!hasConnectedDevice && (
          <div className="rounded-xl bg-[#FFB020]/15 border border-[#FFB020]/30 px-3.5 py-2.5 text-xs">
            No TV connected yet. Selecting media will prompt you to pick a DLNA TV.
          </div>
        )}

        {items.length === 0 ? (
          <div className="py-12 text-center space-y-2">
            <p className="text-sm font-semibold">
              {mediaType === 'VIDEO'
                ? 'No videos available'
                : mediaType === 'PHOTO'
                  ? 'No photos selected'
                  : 'No audio files selected'}
            </p>
            {mediaType !== 'PHOTO' && (
              <p className="text-xs text-[#737B91] dark:text-[#9BA5C2]">
                {mediaType === 'VIDEO'
                  ? 'Select a video from your phone to get started.'
                  : 'Select an audio file from your phone to get started.'}
              </p>
            )}
          </div>
        ) : mediaType === 'PHOTO' ? (
          <div className="grid grid-cols-2 gap-3">
            {items.map((item, idx) => (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelectItemToCast(items, idx)}
                className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] overflow-hidden text-left hover:border-[#2962FF]/50 transition-colors"
              >
                <div className="aspect-[4/3] bg-[#EEF3FF] dark:bg-[#1A237E]/30 overflow-hidden">
                  {item.objectUrl ? (
                    <img
                      src={item.objectUrl}
                      alt={item.displayName}
                      className="w-full h-full object-cover"
                    />
                  ) : (
                    <div className="w-full h-full flex items-center justify-center">
                      <ImageIcon className="w-8 h-8 text-[#00BFA5]" />
                    </div>
                  )}
                </div>
                <div className="p-2.5">
                  <div className="text-xs font-semibold truncate">
                    {item.displayName}
                  </div>
                  <div className="text-[11px] text-[#737B91] dark:text-[#9BA5C2] tabular-nums mt-0.5">
                    {formatFileSize(item.sizeBytes)}
                    {item.width && item.height ? ` · ${item.width}×${item.height}` : ''}
                  </div>
                </div>
              </button>
            ))}
          </div>
        ) : (
          <div className="space-y-3">
            {items.map((item, idx) => (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelectItemToCast(items, idx)}
                className="w-full bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] p-3 flex items-center gap-3 text-left hover:border-[#2962FF]/50 transition-colors"
              >
                <div className="w-16 h-14 rounded-xl bg-[#EEF3FF] dark:bg-[#1A237E]/40 flex items-center justify-center shrink-0 relative overflow-hidden">
                  {mediaType === 'VIDEO' ? (
                    <Film className="w-6 h-6 text-[#2962FF]" />
                  ) : (
                    <Music className="w-6 h-6 text-[#1A237E] dark:text-[#9BA5C2]" />
                  )}
                </div>
                <div className="flex-1 min-w-0">
                  <div className="text-sm font-semibold truncate">
                    {item.displayName}
                  </div>
                  <div className="text-xs text-[#737B91] dark:text-[#9BA5C2] tabular-nums mt-0.5 truncate">
                    {item.durationMs > 0 ? `${formatDurationMs(item.durationMs)} · ` : ''}
                    {formatFileSize(item.sizeBytes)}
                    {item.width && item.height ? ` · ${item.width}×${item.height}` : ''}
                    {` · ${item.extension.toUpperCase()}`}
                  </div>
                </div>
                <div className="w-9 h-9 rounded-xl bg-[#2962FF]/10 text-[#2962FF] flex items-center justify-center shrink-0">
                  <Play className="w-4 h-4 fill-current" />
                </div>
              </button>
            ))}
          </div>
        )}
      </div>

      {items.length > 0 && (
        <div className="px-5 pt-2 pb-5 shrink-0">
          <button
            type="button"
            onClick={() => onSelectItemToCast(items, 0)}
            className="w-full h-[50px] rounded-[14px] bg-[#2962FF] hover:bg-[#1E54E8] text-white text-sm font-semibold transition-colors"
          >
            {mediaType === 'PHOTO' && items.length > 1
              ? `Start Slideshow (${items.length} Photos)`
              : `Cast ${items[0].displayName}`}
          </button>
        </div>
      )}
    </div>
  );
};
