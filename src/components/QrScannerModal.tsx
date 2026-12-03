import React, { useCallback, useEffect, useRef, useState } from 'react';
import jsQR from 'jsqr';
import {
  Camera,
  ImageUp,
  QrCode,
  Wifi,
  Tv,
  X,
  AlertCircle,
} from 'lucide-react';
import { parseQrPayload, type QrScanResult } from '../lib/qrParser';

interface QrScannerModalProps {
  onClose: () => void;
  onDecoded: (result: QrScanResult, rawText: string) => void;
}

interface BarcodeDetectorLike {
  detect: (source: ImageBitmapSource) => Promise<Array<{ rawValue?: string }>>;
}

declare global {
  interface Window {
    BarcodeDetector?: new (options?: { formats?: string[] }) => BarcodeDetectorLike;
  }
}

export const QrScannerModal: React.FC<QrScannerModalProps> = ({
  onClose,
  onDecoded,
}) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const rafRef = useRef<number | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const handledRef = useRef(false);

  const [cameraState, setCameraState] = useState<
    'starting' | 'active' | 'unavailable'
  >('starting');
  const [cameraError, setCameraError] = useState<string | null>(null);
  const [scanFeedback, setScanFeedback] = useState<string | null>(null);
  const [manualPayload, setManualPayload] = useState('');

  const stopCamera = useCallback(() => {
    if (rafRef.current !== null) {
      window.cancelAnimationFrame(rafRef.current);
      rafRef.current = null;
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    if (videoRef.current) {
      videoRef.current.srcObject = null;
    }
  }, []);

  const handlePayloadDetected = useCallback(
    (rawText: string) => {
      if (handledRef.current) return;
      const parsed = parseQrPayload(rawText);
      if (parsed.kind === 'INVALID') {
        setScanFeedback(parsed.reason);
        return;
      }
      handledRef.current = true;
      stopCamera();
      onDecoded(parsed, rawText);
    },
    [onDecoded, stopCamera]
  );

  useEffect(() => {
    let cancelled = false;

    const startCamera = async () => {
      if (
        typeof navigator === 'undefined' ||
        !navigator.mediaDevices?.getUserMedia
      ) {
        setCameraState('unavailable');
        setCameraError(
          'Camera access is unavailable in this browser context. You can upload a QR image or paste a QR payload below.'
        );
        return;
      }

      try {
        const stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: { ideal: 'environment' } },
          audio: false,
        });
        if (cancelled) {
          stream.getTracks().forEach((t) => t.stop());
          return;
        }
        streamRef.current = stream;
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          await videoRef.current.play();
        }
        setCameraState('active');
        setCameraError(null);

        const detector =
          typeof window !== 'undefined' && window.BarcodeDetector
            ? new window.BarcodeDetector({ formats: ['qr_code'] })
            : null;

        let lastScanMs = 0;
        const scanFrame = async (timestamp: number) => {
          if (cancelled || handledRef.current) return;
          const video = videoRef.current;
          const canvas = canvasRef.current;

          if (
            video &&
            canvas &&
            video.readyState >= HTMLMediaElement.HAVE_ENOUGH_DATA &&
            timestamp - lastScanMs > 180
          ) {
            lastScanMs = timestamp;
            const width = video.videoWidth;
            const height = video.videoHeight;
            if (width > 0 && height > 0) {
              canvas.width = width;
              canvas.height = height;
              const ctx = canvas.getContext('2d', { willReadFrequently: true });
              if (ctx) {
                ctx.drawImage(video, 0, 0, width, height);
                if (detector) {
                  try {
                    const barcodes = await detector.detect(canvas);
                    const value = barcodes.find((b) => b.rawValue)?.rawValue;
                    if (value) {
                      handlePayloadDetected(value);
                      return;
                    }
                  } catch {
                    // Fall back to jsQR below
                  }
                }
                const imageData = ctx.getImageData(0, 0, width, height);
                const code = jsQR(imageData.data, width, height, {
                  inversionAttempts: 'attemptBoth',
                });
                if (code?.data) {
                  handlePayloadDetected(code.data);
                  return;
                }
              }
            }
          }

          rafRef.current = window.requestAnimationFrame(scanFrame);
        };

        rafRef.current = window.requestAnimationFrame(scanFrame);
      } catch (err) {
        if (cancelled) return;
        setCameraState('unavailable');
        const message =
          err instanceof Error && err.name === 'NotAllowedError'
            ? 'Camera permission was denied. Allow camera access or scan from a QR image file below.'
            : 'No live camera stream detected. Upload a QR code image or paste a Wi-Fi / TV QR payload below.';
        setCameraError(message);
      }
    };

    startCamera();

    return () => {
      cancelled = true;
      stopCamera();
    };
  }, [handlePayloadDetected, stopCamera]);

  const handleImageUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;

    const img = new Image();
    const objectUrl = URL.createObjectURL(file);
    img.onload = () => {
      try {
        const canvas = document.createElement('canvas');
        canvas.width = img.width;
        canvas.height = img.height;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          setScanFeedback('Could not read uploaded image.');
          return;
        }
        ctx.drawImage(img, 0, 0);
        const imageData = ctx.getImageData(0, 0, img.width, img.height);
        const code = jsQR(imageData.data, img.width, img.height, {
          inversionAttempts: 'attemptBoth',
        });
        if (code?.data) {
          handlePayloadDetected(code.data);
        } else {
          setScanFeedback('No valid QR code found in the selected image.');
        }
      } finally {
        URL.revokeObjectURL(objectUrl);
      }
    };
    img.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      setScanFeedback('Could not load the selected image file.');
    };
    img.src = objectUrl;
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Scan Wi-Fi or TV Pairing QR Code"
      className="absolute inset-0 z-50 bg-black/60 backdrop-blur-[2px] flex items-end sm:items-center justify-center p-3"
    >
      <div className="w-full max-h-[92%] overflow-y-auto bg-white dark:bg-[#161D35] rounded-2xl p-4 border border-[#E7EAF2] dark:border-[#27314F] shadow-xl flex flex-col gap-3">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <div className="w-8 h-8 rounded-xl bg-[#EEF3FF] dark:bg-[#2962FF]/20 flex items-center justify-center">
              <QrCode className="w-4 h-4 text-[#2962FF]" />
            </div>
            <div>
              <h3 className="text-sm font-bold">Scan QR Code</h3>
              <p className="text-[11px] text-[#737B91] dark:text-[#9BA5C2]">
                Wi-Fi configuration or Direct TV pairing
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={() => {
              stopCamera();
              onClose();
            }}
            aria-label="Close QR scanner"
            className="w-10 h-10 flex items-center justify-center rounded-xl hover:bg-black/5 dark:hover:bg-white/10"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Camera Viewport */}
        <div className="relative w-full aspect-[4/3] rounded-xl overflow-hidden bg-[#0E1324] flex items-center justify-center">
          <video
            ref={videoRef}
            playsInline
            muted
            className={`w-full h-full object-cover ${
              cameraState === 'active' ? 'opacity-100' : 'opacity-0'
            }`}
          />
          <canvas ref={canvasRef} className="hidden" />

          {cameraState === 'active' && (
            <div className="absolute inset-0 pointer-events-none flex items-center justify-center">
              <div className="w-44 h-44 border-2 border-[#00BFA5] rounded-2xl shadow-[0_0_0_9999px_rgba(14,19,36,0.45)]" />
            </div>
          )}

          {cameraState === 'starting' && (
            <div className="absolute inset-0 flex flex-col items-center justify-center text-white/80 gap-2 px-4 text-center">
              <Camera className="w-8 h-8 text-[#2962FF] animate-pulse" />
              <span className="text-xs font-medium">Opening device camera...</span>
            </div>
          )}

          {cameraState === 'unavailable' && (
            <div className="absolute inset-0 flex flex-col items-center justify-center text-white/85 gap-2 px-5 text-center">
              <Camera className="w-8 h-8 text-[#737B91]" />
              <p className="text-xs leading-relaxed text-white/75">
                {cameraError}
              </p>
            </div>
          )}
        </div>

        <div className="flex items-center gap-2 text-[11px] text-[#737B91] dark:text-[#9BA5C2]">
          <Wifi className="w-3.5 h-3.5 text-[#00BFA5] shrink-0" />
          <span>Supports</span>
          <code className="px-1.5 py-0.5 rounded bg-[#F7F8FC] dark:bg-[#0E1324] text-[10px]">
            WIFI:...
          </code>
          <Tv className="w-3.5 h-3.5 text-[#2962FF] shrink-0 ml-1" />
          <code className="px-1.5 py-0.5 rounded bg-[#F7F8FC] dark:bg-[#0E1324] text-[10px]">
            shreecast://pair
          </code>
        </div>

        {scanFeedback && (
          <div className="rounded-xl bg-[#E53935]/10 border border-[#E53935]/30 px-3 py-2 flex items-start gap-2 text-xs text-[#E53935]">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{scanFeedback}</span>
          </div>
        )}

        {/* QR Image File & Payload Fallback */}
        <input
          ref={fileInputRef}
          type="file"
          accept="image/*"
          onChange={handleImageUpload}
          className="hidden"
        />
        <button
          type="button"
          onClick={() => fileInputRef.current?.click()}
          className="w-full h-10 rounded-xl border border-[#E7EAF2] dark:border-[#27314F] hover:bg-[#F7F8FC] dark:hover:bg-white/5 text-xs font-semibold flex items-center justify-center gap-2"
        >
          <ImageUp className="w-4 h-4 text-[#2962FF]" />
          Scan QR from Image File
        </button>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (manualPayload.trim()) {
              handlePayloadDetected(manualPayload);
            }
          }}
          className="flex gap-2"
        >
          <input
            type="text"
            value={manualPayload}
            onChange={(e) => setManualPayload(e.target.value)}
            placeholder="Paste WIFI:... or shreecast://pair?... payload"
            aria-label="Paste QR payload"
            className="flex-1 h-10 px-3 rounded-xl border border-[#E7EAF2] dark:border-[#27314F] bg-[#F7F8FC] dark:bg-[#0E1324] text-xs outline-none focus:border-[#2962FF]"
          />
          <button
            type="submit"
            disabled={!manualPayload.trim()}
            className="px-3.5 h-10 rounded-xl bg-[#2962FF] disabled:opacity-40 text-white text-xs font-semibold shrink-0"
          >
            Apply
          </button>
        </form>
      </div>
    </div>
  );
};
