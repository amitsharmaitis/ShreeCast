import React from 'react';
import { AlertCircle, Tv, WifiOff } from 'lucide-react';
import { type CastError } from '../lib/dlnaEngine';

interface ErrorViewProps {
  error: CastError;
  onPrimaryAction: () => void;
  onSecondaryAction: () => void;
}

export const ErrorView: React.FC<ErrorViewProps> = ({
  error,
  onPrimaryAction,
  onSecondaryAction,
}) => {
  const Icon =
    error.code === 'WIFI_DISCONNECTED'
      ? WifiOff
      : error.code === 'NO_TV_FOUND' ||
          error.code === 'CONNECTION_LOST' ||
          error.code === 'UNSUPPORTED_TV'
        ? Tv
        : AlertCircle;

  return (
    <div className="flex flex-col h-full bg-[#F7F8FC] dark:bg-[#0E1324] text-[#151B35] dark:text-[#F3F6FC] px-6 py-8 items-center justify-center text-center">
      <div className="w-16 h-16 rounded-full bg-[#E53935]/12 text-[#E53935] flex items-center justify-center mb-5">
        <Icon className="w-8 h-8" />
      </div>

      <h1 className="text-xl font-bold">{error.title}</h1>
      <p className="text-sm text-[#737B91] dark:text-[#9BA5C2] mt-2 max-w-xs leading-relaxed">
        {error.message}
      </p>

      <div className="w-full mt-7 space-y-2.5">
        <button
          type="button"
          onClick={onPrimaryAction}
          className="w-full h-12 rounded-[14px] bg-[#2962FF] hover:bg-[#1E54E8] text-white text-sm font-semibold transition-colors"
        >
          {error.primaryActionLabel}
        </button>

        {error.secondaryActionLabel && (
          <button
            type="button"
            onClick={onSecondaryAction}
            className="w-full h-12 rounded-[14px] border border-[#E7EAF2] dark:border-[#27314F] bg-white dark:bg-[#161D35] text-sm font-semibold hover:bg-black/5 dark:hover:bg-white/5 transition-colors"
          >
            {error.secondaryActionLabel}
          </button>
        )}
      </div>
    </div>
  );
};
