import React, { useState } from 'react';
import {
  Check,
  Copy,
  HelpCircle,
  QrCode,
  RefreshCw,
  Tv,
  Wifi,
  WifiOff,
  AlertTriangle,
  ArrowLeft,
  X,
} from 'lucide-react';
import { type CastDevice } from '../lib/dlnaEngine';
import { type QrScanResult } from '../lib/qrParser';
import { QrScannerModal } from './QrScannerModal';

interface ConnectDeviceViewProps {
  devices: CastDevice[];
  selectedUdn: string | null;
  isScanning: boolean;
  isConnecting: boolean;
  isWifiConnected: boolean;
  canNavigateBack: boolean;
  connectionError: string | null;
  onBack: () => void;
  onRescan: () => void;
  onSelectDevice: (udn: string) => void;
  onQrDecoded?: (result: QrScanResult, rawText: string) => void;
  onContinue: () => void;
  onConnectLater: () => void;
}

export const ConnectDeviceView: React.FC<ConnectDeviceViewProps> = ({
  devices,
  selectedUdn,
  isScanning,
  isConnecting,
  isWifiConnected,
  canNavigateBack,
  connectionError,
  onBack,
  onRescan,
  onSelectDevice,
  onQrDecoded,
  onContinue,
  onConnectLater,
}) => {
  const [showHelp, setShowHelp] = useState(false);
  const [showQrScanner, setShowQrScanner] = useState(false);
  const [scannedWifi, setScannedWifi] = useState<Extract<
    QrScanResult,
    { kind: 'WIFI_CONFIG' }
  > | null>(null);
  const [copiedWifiPass, setCopiedWifiPass] = useState(false);

  const selectedDevice = devices.find((d) => d.udn === selectedUdn) ?? null;
  const canContinue =
    Boolean(selectedDevice) &&
    Boolean(selectedDevice?.capabilities.hasAvTransport) &&
    !isConnecting;

  return (
    <div className="flex flex-col h-full bg-[#F7F8FC] dark:bg-[#0E1324] text-[#151B35] dark:text-[#F3F6FC] relative">
      {/* Top App Bar */}
      <div className="flex items-center justify-between px-5 h-14 shrink-0">
        <div className="w-11 flex justify-start">
          {canNavigateBack && (
            <button
              type="button"
              onClick={onBack}
              aria-label="Go back"
              className="w-11 h-11 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10 transition-colors"
            >
              <ArrowLeft className="w-5 h-5" />
            </button>
          )}
        </div>
        <h1 className="text-lg font-bold tracking-tight">Connect Device</h1>
        <div className="w-11 flex justify-end">
          <button
            type="button"
            onClick={() => setShowHelp(true)}
            aria-label="Connection help"
            className="w-11 h-11 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10 transition-colors"
          >
            <HelpCircle className="w-5 h-5" />
          </button>
        </div>
      </div>

      {/* Scrollable Body */}
      <div className="flex-1 overflow-y-auto px-5 pb-4 flex flex-col items-center">
        {/* TV-to-Phone Line Art Illustration */}
        <div className="my-3" aria-hidden="true">
          <svg
            width="156"
            height="68"
            viewBox="0 0 156 68"
            fill="none"
            className="text-[#2962FF]"
          >
            <rect
              x="4"
              y="6"
              width="68"
              height="48"
              rx="6"
              stroke="currentColor"
              strokeWidth="2.2"
            />
            <line
              x1="38"
              y1="54"
              x2="38"
              y2="62"
              stroke="currentColor"
              strokeWidth="2.2"
              strokeLinecap="round"
            />
            <line
              x1="22"
              y1="62"
              x2="54"
              y2="62"
              stroke="currentColor"
              strokeWidth="2.2"
              strokeLinecap="round"
            />
            <path
              d="M80 24H101M101 24L96 19.5M101 24L96 28.5"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
            <path
              d="M101 38H80M80 38L85 33.5M80 38L85 42.5"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
            <rect
              x="109"
              y="5"
              width="38"
              height="58"
              rx="7"
              stroke="currentColor"
              strokeWidth="2.2"
            />
            <line
              x1="122"
              y1="11"
              x2="134"
              y2="11"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
            />
          </svg>
        </div>

        <h2 className="text-[22px] font-bold text-[#2962FF] text-center">
          Connect your TV
        </h2>
        <p className="text-[13px] leading-relaxed text-[#737B91] dark:text-[#9BA5C2] text-center mt-1.5 max-w-xs">
          Select your device below and make sure it is connected to the same
          WiFi network as your phone.
        </p>

        {!isWifiConnected && (
          <div className="w-full mt-3 rounded-xl bg-[#FFB020]/15 border border-[#FFB020]/30 px-3.5 py-2.5 flex items-start gap-2.5 text-xs">
            <AlertTriangle className="w-4 h-4 text-[#FFB020] shrink-0 mt-0.5" />
            <span>
              Network offline. Connect to your local WiFi network to scan for TVs.
            </span>
          </div>
        )}

        {scannedWifi && (
          <div className="w-full mt-3 rounded-xl bg-[#00BFA5]/10 border border-[#00BFA5]/30 px-3.5 py-2.5 flex items-start justify-between gap-2.5 text-xs">
            <div className="flex items-start gap-2.5 min-w-0">
              <Wifi className="w-4 h-4 text-[#00BFA5] shrink-0 mt-0.5" />
              <div className="min-w-0">
                <p className="font-semibold text-[#151B35] dark:text-[#F3F6FC] truncate">
                  Wi-Fi QR Ready: {scannedWifi.ssid} ({scannedWifi.security})
                </p>
                <p className="text-[11px] text-[#737B91] dark:text-[#9BA5C2] mt-0.5">
                  Join this Wi-Fi network in system settings, then tap Scan.
                </p>
              </div>
            </div>
            <div className="flex items-center gap-1 shrink-0">
              {scannedWifi.password && (
                <button
                  type="button"
                  onClick={() => {
                    navigator.clipboard?.writeText(scannedWifi.password);
                    setCopiedWifiPass(true);
                    window.setTimeout(() => setCopiedWifiPass(false), 1800);
                  }}
                  className="px-2 py-1 rounded-lg bg-white/80 dark:bg-[#161D35] border border-[#E7EAF2] dark:border-[#27314F] text-[11px] font-semibold flex items-center gap-1"
                >
                  <Copy className="w-3 h-3" />
                  {copiedWifiPass ? 'Copied' : 'Key'}
                </button>
              )}
              <button
                type="button"
                onClick={() => setScannedWifi(null)}
                aria-label="Dismiss Wi-Fi QR notice"
                className="w-7 h-7 flex items-center justify-center rounded-lg hover:bg-black/5 dark:hover:bg-white/10"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>
        )}

        {/* Available Devices Card */}
        <div className="w-full mt-5 bg-white dark:bg-[#161D35] rounded-2xl border border-[#E7EAF2] dark:border-[#27314F] shadow-sm overflow-hidden flex-1 flex flex-col min-h-[210px]">
          <div className="flex items-center justify-between px-4 py-3 border-b border-[#E7EAF2] dark:border-[#27314F]">
            <span className="text-sm font-semibold tabular-nums">
              Available Devices ({devices.length})
            </span>
            <div className="flex items-center gap-1">
              <button
                type="button"
                onClick={() => setShowQrScanner(true)}
                disabled={isConnecting}
                aria-label="Scan QR code for Wi-Fi or TV pairing"
                title="Scan QR Code"
                className="w-10 h-10 flex items-center justify-center rounded-xl text-[#2962FF] hover:bg-[#2962FF]/10 disabled:opacity-40 transition-colors"
              >
                <QrCode className="w-4 h-4" />
              </button>
              <button
                type="button"
                onClick={onRescan}
                disabled={isScanning || isConnecting}
                aria-label="Scan WiFi devices"
                className="w-10 h-10 flex items-center justify-center rounded-xl text-[#2962FF] hover:bg-[#2962FF]/10 disabled:opacity-40 transition-colors"
              >
                <RefreshCw
                  className={`w-4 h-4 ${isScanning ? 'animate-spin' : ''}`}
                />
              </button>
            </div>
          </div>

          {isScanning && (
            <div className="h-1 w-full bg-[#E7EAF2] dark:bg-[#27314F] overflow-hidden">
              <div className="h-full w-1/2 bg-[#2962FF] transition-transform duration-300" />
            </div>
          )}

          <div className="flex-1 overflow-y-auto divide-y divide-[#E7EAF2]/70 dark:divide-[#27314F]">
            {!isWifiConnected ? (
              <div className="p-6 flex flex-col items-center justify-center text-center h-full">
                <WifiOff className="w-9 h-9 text-[#737B91] mb-2" />
                <p className="text-sm font-semibold">WiFi Disconnected</p>
                <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] mt-1">
                  Connect to your home WiFi network, then scan again.
                </p>
              </div>
            ) : isScanning && devices.length === 0 ? (
              <div className="p-6 flex flex-col items-center justify-center text-center h-full">
                <Tv className="w-9 h-9 text-[#2962FF] mb-2" />
                <p className="text-sm font-semibold">Scanning Local Network</p>
                <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] mt-1">
                  Searching for DLNA/UPnP MediaRenderer TVs...
                </p>
              </div>
            ) : devices.length === 0 ? (
              <div className="p-6 flex flex-col items-center justify-center text-center h-full">
                <Tv className="w-9 h-9 text-[#737B91] mb-2" />
                <p className="text-sm font-semibold">No TV Found</p>
                <p className="text-xs text-[#737B91] dark:text-[#9BA5C2] mt-1 max-w-[260px]">
                  Make sure your TV is switched on and connected to the same WiFi network.
                </p>
                <div className="mt-3 flex items-center gap-3">
                  <button
                    type="button"
                    onClick={onRescan}
                    className="text-xs font-semibold text-[#2962FF] hover:underline px-3 py-2"
                  >
                    Scan WiFi Network
                  </button>
                  <button
                    type="button"
                    onClick={() => setShowQrScanner(true)}
                    className="text-xs font-semibold text-[#00BFA5] hover:underline px-3 py-2 flex items-center gap-1"
                  >
                    <QrCode className="w-3.5 h-3.5" />
                    Scan QR Code
                  </button>
                </div>
              </div>
            ) : (
              devices.map((device) => {
                const isSelected = device.udn === selectedUdn;
                const isSupported = device.capabilities.hasAvTransport;
                return (
                  <button
                    key={device.udn}
                    type="button"
                    onClick={() => onSelectDevice(device.udn)}
                    className={`w-full text-left px-4 py-3.5 flex items-center gap-3 transition-colors min-h-[60px] ${
                      isSelected
                        ? 'bg-[#EEF3FF] dark:bg-[#2962FF]/15'
                        : 'hover:bg-[#F7F8FC] dark:hover:bg-white/5'
                    }`}
                  >
                    <div className="w-10 h-10 rounded-xl bg-[#EEF3FF] dark:bg-[#1A237E]/40 flex items-center justify-center shrink-0">
                      <Tv className="w-5 h-5 text-[#2962FF]" />
                    </div>
                    <div className="flex-1 min-w-0">
                      <div className="text-sm font-semibold truncate">
                        {device.friendlyName}
                      </div>
                      <div
                        className={`text-xs truncate ${
                          isSupported
                            ? 'text-[#737B91] dark:text-[#9BA5C2]'
                            : 'text-[#E53935]'
                        }`}
                      >
                        {isSupported
                          ? `${device.manufacturer ?? 'DLNA'} · ${device.ipAddress}`
                          : 'Unsupported (No AVTransport service)'}
                      </div>
                    </div>
                    {isSelected && (
                      <Check
                        className="w-5 h-5 text-[#2962FF] shrink-0"
                        aria-label="Selected"
                      />
                    )}
                  </button>
                );
              })
            )}
          </div>
        </div>

        {connectionError && (
          <p className="mt-2.5 text-xs text-[#E53935] text-center font-medium">
            {connectionError}
          </p>
        )}
      </div>

      {/* Sticky Bottom Thumb-Zone Actions */}
      <div className="px-5 pt-2 pb-5 shrink-0 flex flex-col items-center gap-2">
        <button
          type="button"
          onClick={onContinue}
          disabled={!canContinue}
          className="w-full h-[50px] rounded-[14px] bg-[#2962FF] hover:bg-[#1E54E8] disabled:bg-[#E7EAF2] dark:disabled:bg-[#27314F] disabled:text-[#737B91] text-white font-semibold text-sm transition-colors shadow-sm"
        >
          {isConnecting ? 'Verifying DLNA Services...' : 'Continue'}
        </button>
        <button
          type="button"
          onClick={onConnectLater}
          disabled={isConnecting}
          className="min-h-[44px] px-4 text-sm font-medium text-[#2962FF] hover:underline"
        >
          Connect Later
        </button>
      </div>

      {/* Help Modal */}
      {showHelp && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="TV Connection Guide"
          className="absolute inset-0 z-50 bg-black/45 backdrop-blur-[2px] flex items-end sm:items-center justify-center p-4"
        >
          <div className="w-full bg-white dark:bg-[#161D35] rounded-2xl p-5 border border-[#E7EAF2] dark:border-[#27314F] shadow-xl">
            <div className="flex items-center justify-between mb-3">
              <h3 className="text-base font-bold">TV Connection Guide</h3>
              <button
                type="button"
                onClick={() => setShowHelp(false)}
                aria-label="Close guide"
                className="w-10 h-10 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <ul className="text-xs leading-relaxed text-[#737B91] dark:text-[#9BA5C2] space-y-2">
              <li>1. Turn on your Smart TV and connect it to the same WiFi router as your phone.</li>
              <li>2. Disable VPN or Guest WiFi isolation so SSDP multicast packets reach the TV.</li>
              <li>3. Only DLNA/UPnP MediaRenderer devices exposing AVTransport can cast media.</li>
            </ul>
            <button
              type="button"
              onClick={() => setShowHelp(false)}
              className="mt-4 w-full h-11 rounded-[14px] bg-[#2962FF] text-white text-sm font-semibold"
            >
              Got it
            </button>
          </div>
        </div>
      )}

      {/* QR Code Camera Scanner Modal */}
      {showQrScanner && (
        <QrScannerModal
          onClose={() => setShowQrScanner(false)}
          onDecoded={(result, rawText) => {
            setShowQrScanner(false);
            if (result.kind === 'WIFI_CONFIG') {
              setScannedWifi(result);
            }
            onQrDecoded?.(result, rawText);
          }}
        />
      )}
    </div>
  );
};
