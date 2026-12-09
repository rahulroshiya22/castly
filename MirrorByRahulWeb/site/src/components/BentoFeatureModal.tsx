import { useEffect, useId, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  Check,
  EyeOff,
  Globe,
  Lock,
  Send,
  ShieldCheck,
  Smartphone,
  Wifi,
  X,
  ArrowUpRight,
} from 'lucide-react';
import SpotlightCard from '@/components/reactbits/SpotlightCard/SpotlightCard';
import { BENTO_FEATURES, type FeatureBentoItem } from '@/data/siteContent';

const ICON_MAP: Record<string, typeof Wifi> = {
  tvtouch: Smartphone,
  browser: Globe,
  quicksend: Send,
  lockcast: Lock,
  hotspot: Wifi,
  separate: ShieldCheck,
  privacy: EyeOff,
};

export default function BentoFeatureModal() {
  const [active, setActive] = useState<FeatureBentoItem | null>(null);
  const modalRef = useRef<HTMLDivElement>(null);
  const id = useId();

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setActive(null);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  useEffect(() => {
    if (!active) return;
    const onDown = (e: MouseEvent) => {
      if (modalRef.current && !modalRef.current.contains(e.target as Node)) {
        setActive(null);
      }
    };
    document.addEventListener('mousedown', onDown);
    return () => document.removeEventListener('mousedown', onDown);
  }, [active]);

  return (
    <>
      <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
        {BENTO_FEATURES.map((item) => {
          const Icon = ICON_MAP[item.id] ?? ShieldCheck;
          return (
            <motion.div
              key={item.id}
              layoutId={`bento-card-${item.id}-${id}`}
              onClick={() => setActive(item)}
              whileHover={{ y: -3 }}
              transition={{ type: 'spring', stiffness: 320, damping: 26 }}
              className="cursor-pointer"
            >
              <SpotlightCard
                spotlightColor="rgba(229, 193, 88, 0.22)"
                borderGlow={1.1}
                theme="dark"
                className="h-full rounded-3xl border border-[#E5B95C]/20 bg-[#0D0E14]/90 p-6 transition-colors hover:border-[#E5B95C]/55"
              >
                <div className="flex items-start justify-between gap-3">
                  <div className="flex h-11 w-11 items-center justify-center rounded-2xl border border-[#E5B95C]/30 bg-[#E5B95C]/10 text-[#E5B95C]">
                    <Icon className="h-5 w-5" />
                  </div>
                  <span className="rounded-full border border-[#E5B95C]/25 bg-[#161822] px-2.5 py-1 text-[10px] font-bold tracking-wider text-[#F4DC8B] uppercase">
                    {item.badge}
                  </span>
                </div>

                <h3 className="mt-5 text-lg font-bold text-[#F8F6F0]">{item.title}</h3>
                <p className="mt-1.5 text-sm leading-relaxed text-[#B4B0A6]">{item.subtitle}</p>

                <div className="mt-5 flex items-center gap-1.5 text-xs font-semibold text-[#E5B95C]">
                  <span>Inspect details</span>
                  <ArrowUpRight className="h-3.5 w-3.5" />
                </div>
              </SpotlightCard>
            </motion.div>
          );
        })}
      </div>

      <AnimatePresence>
        {active && (
          <motion.div
            className="fixed inset-0 z-50 flex items-center justify-center p-4"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
          >
            <div className="absolute inset-0 bg-black/75 backdrop-blur-md" />
            <motion.div
              ref={modalRef}
              layoutId={`bento-card-${active.id}-${id}`}
              className="luxury-glass luxury-gold-border relative z-10 w-full max-w-lg rounded-3xl p-7 shadow-2xl"
            >
              {(() => {
                const Icon = ICON_MAP[active.id] ?? ShieldCheck;
                return (
                  <div className="flex items-start justify-between gap-4">
                    <div className="flex items-center gap-3.5">
                      <div className="flex h-12 w-12 items-center justify-center rounded-2xl border border-[#E5B95C]/40 bg-[#E5B95C]/15 text-[#E5B95C]">
                        <Icon className="h-6 w-6" />
                      </div>
                      <div>
                        <span className="text-[11px] font-bold tracking-widest text-[#E5B95C] uppercase">
                          {active.badge}
                        </span>
                        <h3 className="text-xl font-bold text-[#F8F6F0]">{active.title}</h3>
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => setActive(null)}
                      aria-label="Close details"
                      className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-full border border-[#E5B95C]/25 bg-[#0B0C10] text-[#B4B0A6] hover:text-[#F4DC8B]"
                    >
                      <X className="h-4 w-4" />
                    </button>
                  </div>
                );
              })()}

              <p className="mt-5 text-sm leading-relaxed text-[#D8D4CA]">{active.description}</p>

              <ul className="mt-5 space-y-2.5 border-t border-[#E5B95C]/15 pt-5">
                {active.bullets.map((b) => (
                  <li key={b} className="flex items-start gap-2.5 text-sm text-[#F8F6F0]">
                    <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-[#2ECC8F]/15 text-[#2ECC8F]">
                      <Check className="h-3.5 w-3.5" />
                    </span>
                    <span>{b}</span>
                  </li>
                ))}
              </ul>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>
    </>
  );
}
