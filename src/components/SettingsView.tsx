import React, { useState } from 'react';
import { ArrowLeft, Moon, RotateCcw, Sun, Trash2 } from 'lucide-react';
import { ShreeCastLogo } from './ShreeCastLogo';

interface SettingsViewProps {
  isDark: boolean;
  autoReconnect: boolean;
  discoveryTimeoutSec: number;
  savedDevice: { udn: string; friendlyName: string } | null;
  onBack: () => void;
  onToggleTheme: (dark: boolean) => void;
  onToggleAutoReconnect: (enabled: boolean) => void;
  onChangeDiscoveryTimeout: (seconds: number) => void;
  onForgetSavedDevice: () => void;
  onResetAppData: () => void;
}

export const SettingsView: React.FC<SettingsViewProps> = ({
  isDark,
  autoReconnect,
  discoveryTimeoutSec,
  savedDevice,
  onBack,
  onToggleTheme,
  onToggleAutoReconnect,
  onChangeDiscoveryTimeout,
  onForgetSavedDevice,
  onResetAppData,
}) => {
  const [confirmResetOpen, setConfirmResetOpen] = useState(false);

  return (
    <div className="flex flex-col h-full bg-[#F7F8FC] dark:bg-[#0E1324] text-[#151B35] dark:text-[#F3F6FC] relative">
      <div className="flex items-center gap-3 px-4 h-14 shrink-0 border-b border-[#E7EAF2] dark:border-[#27314F]">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back to Home"
          className="w-11 h-11 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10"
        >
          <ArrowLeft className="w-5 h-5" />
        </button>
        <h1 className="text-base font-bold">Settings</h1>
      </div>

      <div className="flex-1 overflow-y-auto px-5 py-4 space-y-4">
        {/* Theme Selector */}
        <section className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] p-4 space-y-3">
          <h2 className="text-sm font-bold">Appearance</h2>
          <div className="grid grid-cols-2 gap-2 p-1 rounded-xl bg-[#F7F8FC] dark:bg-[#0E1324]">
            <button
              type="button"
              onClick={() => onToggleTheme(false)}
              className={`h-10 rounded-lg text-xs font-semibold flex items-center justify-center gap-1.5 transition-colors ${
                !isDark
                  ? 'bg-white text-[#151B35] shadow-sm'
                  : 'text-[#9BA5C2] hover:text-white'
              }`}
            >
              <Sun className="w-4 h-4" />
              Light
            </button>
            <button
              type="button"
              onClick={() => onToggleTheme(true)}
              className={`h-10 rounded-lg text-xs font-semibold flex items-center justify-center gap-1.5 transition-colors ${
                isDark
                  ? 'bg-[#2962FF] text-white shadow-sm'
                  : 'text-[#737B91] hover:text-[#151B35]'
              }`}
            >
              <Moon className="w-4 h-4" />
              Dark
            </button>
          </div>
        </section>

        {/* Discovery & Reconnect */}
        <section className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] p-4 space-y-4">
          <div className="flex items-center justify-between gap-3">
            <div>
              <h2 className="text-sm font-bold">Revalidate Last TV</h2>
              <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] mt-0.5">
                Verify saved TV availability when scanning.
              </p>
            </div>
            <button
              type="button"
              role="switch"
              aria-checked={autoReconnect}
              aria-label="Toggle auto revalidate saved TV"
              onClick={() => onToggleAutoReconnect(!autoReconnect)}
              className={`w-12 h-7 rounded-full transition-colors p-0.5 shrink-0 ${
                autoReconnect ? 'bg-[#00BFA5]' : 'bg-[#737B91]/40'
              }`}
            >
              <span
                className={`block w-6 h-6 rounded-full bg-white shadow-sm transition-transform ${
                  autoReconnect ? 'translate-x-5' : 'translate-x-0'
                }`}
              />
            </button>
          </div>

          <div className="space-y-1.5 pt-2 border-t border-[#E7EAF2] dark:border-[#27314F]">
            <div className="flex items-center justify-between text-xs font-semibold">
              <label htmlFor="ssdp-timeout-slider">SSDP Scan Timeout</label>
              <span className="tabular-nums text-[#2962FF]">
                {discoveryTimeoutSec}s
              </span>
            </div>
            <input
              id="ssdp-timeout-slider"
              type="range"
              min={5}
              max={25}
              value={discoveryTimeoutSec}
              onChange={(e) => onChangeDiscoveryTimeout(Number(e.target.value))}
              className="w-full accent-[#2962FF]"
            />
          </div>
        </section>

        {/* Saved TV */}
        <section className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] p-4 space-y-2">
          <h2 className="text-sm font-bold">Saved TV</h2>
          {savedDevice ? (
            <div className="flex items-center justify-between gap-2">
              <div className="min-w-0">
                <div className="text-xs font-semibold truncate">
                  {savedDevice.friendlyName}
                </div>
                <div className="text-[11px] font-mono text-[#737B91] dark:text-[#9BA5C2] truncate">
                  {savedDevice.udn}
                </div>
              </div>
              <button
                type="button"
                onClick={onForgetSavedDevice}
                aria-label="Forget saved TV"
                className="w-10 h-10 flex items-center justify-center rounded-xl text-[#E53935] hover:bg-[#E53935]/10 shrink-0"
              >
                <Trash2 className="w-4 h-4" />
              </button>
            </div>
          ) : (
            <p className="text-xs text-[#737B91] dark:text-[#9BA5C2]">
              No saved TV stored locally.
            </p>
          )}
        </section>

        {/* Data & Privacy */}
        <section className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] p-4 space-y-3">
          <div>
            <h2 className="text-sm font-bold">Data & Privacy</h2>
            <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] mt-0.5 leading-relaxed">
              Clear recent devices, casting history, and preferences without
              affecting files on your device.
            </p>
          </div>
          <button
            type="button"
            onClick={() => setConfirmResetOpen(true)}
            className="w-full h-11 rounded-[14px] border border-[#E53935]/40 text-[#E53935] hover:bg-[#E53935]/8 text-xs font-semibold flex items-center justify-center gap-2 transition-colors"
          >
            <RotateCcw className="w-4 h-4" />
            Reset App Data
          </button>
        </section>

        {/* About */}
        <section className="bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] p-4 space-y-2">
          <div className="flex items-center gap-2.5">
            <ShreeCastLogo className="w-9 h-9 shrink-0" />
            <h2 className="text-sm font-bold">About ShreeCast</h2>
          </div>
          <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] leading-relaxed">
            Offline-first local WiFi DLNA/UPnP caster. Supports local videos and
            photos on compatible MediaRenderer TVs without internet or cloud
            accounts.
          </p>
        </section>
      </div>

      {/* Reset Confirmation Modal */}
      {confirmResetOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Confirm Reset App Data"
          className="absolute inset-0 z-50 bg-black/45 backdrop-blur-[2px] flex items-end sm:items-center justify-center p-4"
        >
          <div className="w-full bg-white dark:bg-[#161D35] rounded-2xl p-5 border border-[#E7EAF2] dark:border-[#27314F] shadow-xl space-y-4">
            <div className="space-y-1.5">
              <h3 className="text-base font-bold">Reset App Data?</h3>
              <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] leading-relaxed">
                This clears saved recent TVs, casting history, and app preferences,
                and stops any active casting session. Your local media files will
                not be deleted.
              </p>
            </div>
            <div className="grid grid-cols-2 gap-2.5">
              <button
                type="button"
                onClick={() => setConfirmResetOpen(false)}
                className="h-11 rounded-[14px] border border-[#E7EAF2] dark:border-[#27314F] text-xs font-semibold"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  setConfirmResetOpen(false);
                  onResetAppData();
                }}
                className="h-11 rounded-[14px] bg-[#E53935] hover:bg-[#D32F2F] text-white text-xs font-semibold"
              >
                Reset
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
