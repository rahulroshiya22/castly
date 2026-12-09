import { useEffect, useMemo, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import QRCode from 'qrcode';
import { Copy, Check, QrCode, X } from 'lucide-react';
import { PHONE_APK_PATH, TV_APK_PATH } from '@/data/siteContent';

interface QrDownloadModalProps {
  open: boolean;
  initialTarget?: 'phone' | 'tv' | 'web';
  onClose: () => void;
}

export default function QrDownloadModal({
  open,
  initialTarget = 'phone',
  onClose,
}: QrDownloadModalProps) {
  const [target, setTarget] = useState<'phone' | 'tv' | 'web'>(initialTarget);
  const [host, setHost] = useState<string>(() => {
    if (typeof window === 'undefined') return '10.168.188.180:8090';
    return window.location.hostname === 'localhost' || window.location.hostname === '127.0.0.1'
      ? '10.168.188.180:8090'
      : window.location.host;
  });
  const [svgHtml, setSvgHtml] = useState<string>('');
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    if (open) setTarget(initialTarget);
  }, [open, initialTarget]);

  const fullUrl = useMemo(() => {
    const clean = host.trim().replace(/^https?:\/\//i, '').replace(/\/+$/, '') || '10.168.188.180:8090';
    const proto = typeof window !== 'undefined' && window.location.protocol === 'https:' ? 'https:' : 'http:';
    const isLocalDefault = typeof window !== 'undefined' && (window.location.hostname === 'localhost' || window.location.hostname === '127.0.0.1');
    const baseSubpath = typeof window !== 'undefined' && !isLocalDefault
      ? window.location.pathname.replace(/\/index\.html$/, '').replace(/\/+$/, '')
      : '';
    const rel = target === 'phone' ? PHONE_APK_PATH : target === 'tv' ? TV_APK_PATH : '';
    const suffix = rel ? '/' + rel.replace(/^\.\//, '') : '/';
    return `${proto}//${clean}${baseSubpath}${suffix}`;
  }, [host, target]);

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    QRCode.toString(fullUrl, {
      type: 'svg',
      margin: 2,
      color: { dark: '#0B0C10', light: '#FFFDF8' },
    })
      .then((svg) => {
        if (!cancelled) setSvgHtml(svg);
      })
      .catch(() => {
        if (!cancelled) setSvgHtml('');
      });
    return () => {
      cancelled = true;
    };
  }, [open, fullUrl]);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(fullUrl);
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch {
      /* clipboard ignored */
    }
  };

  return (
    <AnimatePresence>
      {open && (
        <motion.div
          className="fixed inset-0 z-50 flex items-center justify-center p-4"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
        >
          <div className="absolute inset-0 bg-black/80 backdrop-blur-md" onClick={onClose} />
          <motion.div
            role="dialog"
            aria-modal="true"
            aria-label="Instant Phone QR Installer"
            initial={{ opacity: 0, scale: 0.94, y: 14 }}
            animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={{ opacity: 0, scale: 0.95, y: 10 }}
            transition={{ type: 'spring', stiffness: 320, damping: 28 }}
            className="luxury-glass luxury-gold-border relative z-10 w-full max-w-md rounded-3xl p-6 shadow-2xl"
          >
            <div className="flex items-start justify-between gap-4">
              <div className="flex items-center gap-2.5">
                <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-[#E5B95C]/15 text-[#E5B95C]">
                  <QrCode className="h-5 w-5" />
                </span>
                <div>
                  <h3 className="text-lg font-bold text-[#F8F6F0]">Instant Phone Install QR</h3>
                  <p className="text-xs text-[#B4B0A6]">Scan with any Android phone camera on your Wi-Fi</p>
                </div>
              </div>
              <button
                type="button"
                onClick={onClose}
                aria-label="Close QR dialog"
                className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-full border border-[#E5B95C]/25 bg-[#0B0C10] text-[#B4B0A6] hover:text-[#F4DC8B]"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="mt-5 grid grid-cols-3 gap-2 rounded-full border border-[#E5B95C]/20 bg-[#0B0C10] p-1">
              {(['phone', 'tv', 'web'] as const).map((key) => {
                const active = target === key;
                const label = key === 'phone' ? 'Phone APK' : key === 'tv' ? 'TV APK' : 'Web App';
                return (
                  <button
                    key={key}
                    type="button"
                    onClick={() => setTarget(key)}
                    className={`relative cursor-pointer rounded-full py-2 text-xs font-semibold transition-colors ${
                      active ? 'text-[#060506]' : 'text-[#B4B0A6] hover:text-[#F8F6F0]'
                    }`}
                  >
                    {active && (
                      <motion.span
                        layoutId="qrTargetPill"
                        className="bg-gold-metallic absolute inset-0 rounded-full"
                        transition={{ type: 'spring', stiffness: 360, damping: 28 }}
                      />
                    )}
                    <span className="relative z-10">{label}</span>
                  </button>
                );
              })}
            </div>

            <div className="mt-5 flex justify-center">
              <div
                className="h-52 w-52 overflow-hidden rounded-2xl border-2 border-[#E5B95C] bg-[#FFFDF8] p-2.5 shadow-lg"
                dangerouslySetInnerHTML={{ __html: svgHtml }}
              />
            </div>

            <div className="mt-4">
              <label className="block text-[11px] font-semibold tracking-wider text-[#B4B0A6] uppercase">
                PC Host / IP for Phone Browser
              </label>
              <input
                type="text"
                value={host}
                onChange={(e) => setHost(e.target.value)}
                className="mt-1.5 w-full rounded-xl border border-[#E5B95C]/25 bg-[#0B0C10] px-3 py-2 font-mono text-xs text-[#F8F6F0] outline-none focus:border-[#E5B95C]"
              />
            </div>

            <div className="mt-3 flex items-center justify-between gap-2 rounded-xl border border-[#E5B95C]/15 bg-[#0B0C10] px-3 py-2">
              <span className="truncate font-mono text-[11px] text-[#E5B95C]">{fullUrl}</span>
              <button
                type="button"
                onClick={handleCopy}
                className="flex shrink-0 cursor-pointer items-center gap-1 rounded-lg bg-[#E5B95C]/15 px-2.5 py-1 text-[11px] font-semibold text-[#F4DC8B] hover:bg-[#E5B95C]/25"
              >
                {copied ? <Check className="h-3.5 w-3.5" /> : <Copy className="h-3.5 w-3.5" />}
                <span>{copied ? 'Copied' : 'Copy'}</span>
              </button>
            </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
