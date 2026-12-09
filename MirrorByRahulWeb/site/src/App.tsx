import { Suspense, lazy, useEffect, useState } from 'react';
import { AnimatePresence, MotionConfig, motion } from 'motion/react';
import {
  Check,
  Copy,
  Download,
  Instagram,
  Laptop,
  Menu,
  QrCode,
  Shield,
  Smartphone,
  Sparkles,
  Tv,
  X,
} from 'lucide-react';
import BlurText from '@/components/reactbits/BlurText/BlurText';
import ShinyText from '@/components/reactbits/ShinyText/ShinyText';
import CountUp from '@/components/reactbits/CountUp/CountUp';
import Magnet from '@/components/reactbits/Magnet/Magnet';
import Beams from '@/components/reactbits/Beams/Beams';
import ObsidianButton from '@/components/ObsidianButton';
import BentoFeatureModal from '@/components/BentoFeatureModal';
import WebCompanionStudio from '@/components/WebCompanionStudio';
import SetupWalkthrough from '@/components/SetupWalkthrough';
import ObsidianFaq from '@/components/ObsidianFaq';
import QrDownloadModal from '@/components/QrDownloadModal';
import {
  INSTAGRAM_HANDLE,
  INSTAGRAM_URL,
  LAPTOP_EXE_URL,
  MODE_SPECS,
  PHONE_APK_PATH,
  SHOWCASE_VISUALS,
  TV_APK_PATH,
  type CastModeKey,
} from '@/data/siteContent';

const Stage3DScene = lazy(() => import('@/components/Stage3DScene'));

const NAV_LINKS = [
  { id: 'hero', label: 'Preview' },
  { id: 'studio', label: 'Web Remote' },
  { id: 'features', label: 'Features' },
  { id: 'setup', label: 'Setup' },
  { id: 'downloads', label: 'Downloads' },
  { id: 'creator', label: 'Creator' },
];

export default function App() {
  const [heroMode, setHeroMode] = useState<CastModeKey>('cast');
  const [activeNav, setActiveNav] = useState<string>('hero');
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [qrOpen, setQrOpen] = useState(false);
  const [qrTarget, setQrTarget] = useState<'phone' | 'tv' | 'web'>('phone');
  const [copiedIg, setCopiedIg] = useState(false);
  const [reducedMotion, setReducedMotion] = useState<boolean>(() => {
    if (typeof window === 'undefined' || !window.matchMedia) return false;
    return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  });

  useEffect(() => {
    const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
    setReducedMotion(mq.matches);
    const handler = (e: MediaQueryListEvent) => setReducedMotion(e.matches);
    mq.addEventListener('change', handler);
    return () => mq.removeEventListener('change', handler);
  }, []);

  useEffect(() => {
    const sections = NAV_LINKS.map((n) => document.getElementById(n.id)).filter(Boolean) as HTMLElement[];
    if (sections.length === 0) return;
    const obs = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            setActiveNav(entry.target.id);
          }
        }
      },
      { threshold: 0.35 }
    );
    sections.forEach((s) => obs.observe(s));
    return () => obs.disconnect();
  }, []);

  const openQrFor = (target: 'phone' | 'tv' | 'web') => {
    setQrTarget(target);
    setQrOpen(true);
  };

  const handleCopyIg = async () => {
    try {
      await navigator.clipboard.writeText(INSTAGRAM_HANDLE);
    } catch {
      /* ignore clipboard fallback */
    }
    setCopiedIg(true);
    setTimeout(() => setCopiedIg(false), 2000);
  };

  const modeSpec = MODE_SPECS[heroMode];

  return (
    <MotionConfig reducedMotion="user">
      <div className="relative min-h-screen bg-[#060506] pb-20 text-[#F8F6F0] md:pb-0">
        {/* Floating Obsidian Header */}
        <header className="sticky top-0 z-40 px-3 pt-3 sm:px-6">
          <div className="luxury-glass mx-auto flex max-w-6xl items-center justify-between rounded-full px-4 py-2.5 shadow-2xl">
            <a href="#hero" className="flex items-center gap-3">
              <img
                src="./assets/logo.png"
                alt="Castly BY RAHUL ROSHIYA"
                className="h-9 w-9 rounded-xl border border-[#E5B95C]/40 object-cover"
              />
              <div className="leading-tight">
                <div className="text-sm font-extrabold tracking-tight text-[#F8F6F0]">Castly</div>
                <div className="text-[10px] font-bold tracking-[0.18em] text-[#E5B95C]">BY RAHUL ROSHIYA</div>
              </div>
            </a>

            <nav className="hidden items-center gap-1 lg:flex" aria-label="Primary Navigation">
              {NAV_LINKS.map((item) => {
                const isActive = activeNav === item.id;
                return (
                  <a
                    key={item.id}
                    href={`#${item.id}`}
                    onClick={() => setActiveNav(item.id)}
                    className={`relative rounded-full px-3.5 py-1.5 text-xs font-semibold transition-colors ${
                      isActive ? 'text-[#060506]' : 'text-[#B4B0A6] hover:text-[#F8F6F0]'
                    }`}
                  >
                    {isActive && (
                      <motion.span
                        layoutId="desktopNavPill"
                        className="bg-gold-metallic absolute inset-0 rounded-full"
                        transition={{ type: 'spring', stiffness: 360, damping: 28 }}
                      />
                    )}
                    <span className="relative z-10">{item.label}</span>
                  </a>
                );
              })}
            </nav>

            <div className="flex items-center gap-2">
              <a
                href={INSTAGRAM_URL}
                target="_blank"
                rel="noopener noreferrer"
                className="hidden items-center gap-1.5 rounded-full border border-[#E5B95C]/25 bg-[#0B0C10]/90 px-3 py-1.5 text-xs font-semibold text-[#F4DC8B] hover:border-[#E5B95C] sm:inline-flex"
              >
                <Instagram className="h-3.5 w-3.5 text-[#E5B95C]" />
                <span>{INSTAGRAM_HANDLE}</span>
              </a>

              <a href="#downloads" className="hidden sm:inline-block">
                <ObsidianButton className="px-4 py-2 text-xs">
                  <Download className="h-3.5 w-3.5" />
                  <span>Get Apps</span>
                </ObsidianButton>
              </a>

              <button
                type="button"
                aria-label="Open menu"
                onClick={() => setMobileMenuOpen((v) => !v)}
                className="flex h-9 w-9 cursor-pointer items-center justify-center rounded-full border border-[#E5B95C]/30 bg-[#0B0C10] text-[#F4DC8B] lg:hidden"
              >
                {mobileMenuOpen ? <X className="h-4 w-4" /> : <Menu className="h-4 w-4" />}
              </button>
            </div>
          </div>

          <AnimatePresence>
            {mobileMenuOpen && (
              <motion.div
                initial={{ opacity: 0, y: -8 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -8 }}
                className="luxury-glass luxury-gold-border mx-auto mt-2 max-w-6xl rounded-3xl p-4 lg:hidden"
              >
                <div className="grid grid-cols-2 gap-2">
                  {NAV_LINKS.map((item) => (
                    <a
                      key={item.id}
                      href={`#${item.id}`}
                      onClick={() => {
                        setActiveNav(item.id);
                        setMobileMenuOpen(false);
                      }}
                      className="rounded-2xl border border-[#E5B95C]/15 bg-[#0B0C10]/80 px-4 py-2.5 text-center text-sm font-semibold text-[#F8F6F0]"
                    >
                      {item.label}
                    </a>
                  ))}
                </div>
              </motion.div>
            )}
          </AnimatePresence>
        </header>

        <main className="relative z-10">
          {/* 1. HERO STAGE WITH INTERACTIVE 3D PHONE->TV DIORAMA */}
          <section id="hero" className="relative overflow-hidden">
            {!reducedMotion && (
              <div className="pointer-events-none absolute inset-0 z-0 opacity-28">
                <Beams
                  color="#E5B95C"
                  backgroundColor="#060506"
                  beamWidth={0.38}
                  speed={1.0}
                  opacity={0.45}
                  brightness={0.85}
                  quality={0.5}
                  mouseInteraction={false}
                  paused={qrOpen || activeNav !== 'hero'}
                  dpr={1}
                  className="h-full w-full"
                />
              </div>
            )}
            <div className="relative z-10 mx-auto max-w-6xl px-4 pt-10 pb-16 sm:px-6 sm:pt-14">
            <div className="grid grid-cols-1 items-center gap-10 lg:grid-cols-12">
              <div className="lg:col-span-6">
                <div className="inline-flex items-center gap-2 rounded-full border border-[#E5B95C]/35 bg-[#12131A]/85 px-3.5 py-1.5 text-[11px] font-bold tracking-wider text-[#F4DC8B] uppercase backdrop-blur-md">
                  <Sparkles className="h-3.5 w-3.5 text-[#E5B95C]" />
                  <span>Phone App · TV App · Web Companion</span>
                </div>

                <h1 className="mt-5 text-4xl leading-[1.08] font-extrabold tracking-tight text-[#F8F6F0] sm:text-5xl lg:text-[3.4rem]">
                  {reducedMotion ? (
                    <span>Cinema-Grade Wireless</span>
                  ) : (
                    <BlurText
                      text="Cinema-Grade Wireless"
                      animateBy="words"
                      direction="bottom"
                      delay={55}
                      trigger="load"
                    />
                  )}{' '}
                  <ShinyText
                    text="Castly BY RAHUL ROSHIYA"
                    color="#E5B95C"
                    shineColor="#FFF5D6"
                    speed={3.2}
                    trigger="hover"
                    className="font-serif italic font-semibold"
                  />
                </h1>

                <p className="mt-4 max-w-xl text-base leading-relaxed text-[#B4B0A6]">
                  {modeSpec.summary}
                </p>

                {/* Interactive Mode Switcher controlling the 3D Stage */}
                <div className="mt-6 flex flex-wrap gap-2">
                  {(Object.keys(MODE_SPECS) as CastModeKey[]).map((key) => {
                    const active = heroMode === key;
                    return (
                      <button
                        key={key}
                        type="button"
                        onClick={() => setHeroMode(key)}
                        className={`relative cursor-pointer whitespace-nowrap rounded-full border px-4 py-2 text-xs font-bold transition-colors ${
                          active
                            ? 'border-[#E5B95C] text-[#060506]'
                            : 'border-[#E5B95C]/25 bg-[#0B0C10]/80 text-[#B4B0A6] hover:border-[#E5B95C]/60 hover:text-[#F8F6F0]'
                        }`}
                      >
                        {active && (
                          <motion.span
                            layoutId="heroModePill"
                            className="bg-gold-metallic absolute inset-0 rounded-full"
                            transition={{ type: 'spring', stiffness: 360, damping: 28 }}
                          />
                        )}
                        <span className="relative z-10">{MODE_SPECS[key].label}</span>
                      </button>
                    );
                  })}
                </div>

                <div className="mt-7 flex flex-wrap items-center gap-3">
                  <a href={PHONE_APK_PATH} download="Castly-Phone.apk">
                    <ObsidianButton>
                      <Smartphone className="h-4 w-4" />
                      <span>Download Phone APK</span>
                    </ObsidianButton>
                  </a>

                  <ObsidianButton variant="glass" onClick={() => openQrFor('phone')}>
                    <QrCode className="h-4 w-4 text-[#E5B95C]" />
                    <span>Scan Phone QR</span>
                  </ObsidianButton>

                  <a href="#studio">
                    <ObsidianButton variant="glass">
                      <Tv className="h-4 w-4 text-[#E5B95C]" />
                      <span>Open Web Remote</span>
                    </ObsidianButton>
                  </a>
                </div>
              </div>

              {/* Right 3D Interactive Stage */}
              <div className="lg:col-span-6">
                <Suspense
                  fallback={
                    <div className="luxury-glass luxury-gold-border flex h-[380px] items-center justify-center rounded-3xl text-xs font-semibold text-[#E5B95C]">
                      Loading Interactive 3D Stage…
                    </div>
                  }
                >
                  <Stage3DScene mode={heroMode} reducedMotion={reducedMotion} />
                </Suspense>

                <div className="mt-3 flex items-center justify-between rounded-2xl border border-[#E5B95C]/20 bg-[#0B0C10]/90 px-4 py-3 text-xs">
                  <span className="font-bold text-[#F4DC8B]">{modeSpec.title}</span>
                  <span className="rounded-full bg-[#2ECC8F]/15 px-2.5 py-0.5 font-semibold text-[#2ECC8F]">
                    {modeSpec.highlight}
                  </span>
                </div>
              </div>
            </div>

            {/* Animated Metrics Strip */}
            <div className="mt-12 grid grid-cols-2 gap-3 sm:grid-cols-4">
              {[
                { num: 4, suffix: '-Way', label: 'TV / Phone / Both / Mute' },
                { num: 1, suffix: '-Phone', label: 'Hotspot Works Zero Router' },
                { num: 31, suffix: ' MB', label: 'Ultra-Light TV Memory' },
                { num: 0, suffix: '%', label: 'Touch On Built-In Miracast' },
              ].map((stat) => (
                <div
                  key={stat.label}
                  className="luxury-glass rounded-2xl px-4 py-4 text-center"
                >
                  <div className="text-2xl font-extrabold text-[#F4DC8B] sm:text-3xl">
                    <CountUp to={stat.num} duration={1.4} suffix={stat.suffix} />
                  </div>
                  <div className="mt-1 text-xs font-medium text-[#B4B0A6]">{stat.label}</div>
                </div>
              ))}
            </div>
            </div>
          </section>

          {/* 2. GENERATED LUXURY VISUAL GALLERY */}
          <section className="mx-auto max-w-6xl px-4 pt-2 pb-10 sm:px-6">
            <div className="grid grid-cols-1 gap-5 md:grid-cols-3">
              {SHOWCASE_VISUALS.map((card) => (
                <div
                  key={card.title}
                  className="luxury-glass group overflow-hidden rounded-3xl transition-[border-color] duration-300 hover:border-[#E5B95C]/60"
                >
                  <div className="relative h-48 overflow-hidden bg-[#08090C]">
                    <img
                      src={card.src}
                      alt={card.title}
                      className="h-full w-full object-cover transition-transform duration-500 group-hover:scale-105"
                      loading="lazy"
                    />
                    <span className="bg-[#060506]/85 absolute top-3 left-3 rounded-full border border-[#E5B95C]/35 px-2.5 py-1 text-[10px] font-bold tracking-wider text-[#F4DC8B] backdrop-blur-md">
                      {card.tag}
                    </span>
                  </div>
                  <div className="p-5">
                    <h3 className="text-base font-bold text-[#F8F6F0]">{card.title}</h3>
                    <p className="mt-1.5 text-xs leading-relaxed text-[#B4B0A6]">{card.desc}</p>
                  </div>
                </div>
              ))}
            </div>
          </section>

          {/* 3. WEB COMPANION STUDIO & INTERACTIVE AUDIO MATRIX */}
          <section id="studio" className="mx-auto max-w-6xl px-4 py-12 sm:px-6">
            <WebCompanionStudio />
          </section>

          {/* 3. EXPANDABLE BENTO FEATURE SHOWCASE */}
          <section id="features" className="mx-auto max-w-6xl px-4 py-14 sm:px-6">
            <div className="mb-8 max-w-2xl">
              <span className="text-xs font-bold tracking-widest text-[#E5B95C] uppercase">
                Engineered For Everyday Simplicity
              </span>
              <h2 className="mt-2 text-3xl font-extrabold text-[#F8F6F0] sm:text-4xl">
                Every Feature Tuned Without Tech Clutter
              </h2>
              <p className="mt-2 text-sm text-[#B4B0A6]">
                Tap any card to explore how the Phone app, Android TV app, and Browser Companion work together seamlessly.
              </p>
            </div>
            <BentoFeatureModal />
          </section>

          {/* 4. GSAP SCROLL WALKTHROUGH */}
          <section id="setup" className="mx-auto max-w-6xl px-4 py-14 sm:px-6">
            <div className="mb-8 max-w-2xl">
              <span className="text-xs font-bold tracking-widest text-[#E5B95C] uppercase">
                3-Step Launch
              </span>
              <h2 className="mt-2 text-3xl font-extrabold text-[#F8F6F0] sm:text-4xl">
                Connected in Seconds on Wi-Fi or Hotspot
              </h2>
            </div>
            <SetupWalkthrough />
          </section>

          {/* 5. DOWNLOAD PORTAL FOR PHONE + TV APKs */}
          <section id="downloads" className="mx-auto max-w-6xl px-4 py-14 sm:px-6">
            <div className="mb-8 max-w-2xl">
              <span className="text-xs font-bold tracking-widest text-[#E5B95C] uppercase">
                Direct Signed Builds
              </span>
              <h2 className="mt-2 text-3xl font-extrabold text-[#F8F6F0] sm:text-4xl">
                Install Castly BY RAHUL ROSHIYA on Phone, Laptop &amp; Smart TV
              </h2>
            </div>

            <div className="grid grid-cols-1 gap-6 md:grid-cols-3">
              <div className="luxury-glass luxury-gold-border flex flex-col justify-between rounded-3xl p-7">
                <div>
                  <div className="flex items-center justify-between">
                    <span className="inline-flex h-11 w-11 items-center justify-center rounded-2xl bg-[#E5B95C]/15 text-[#E5B95C]">
                      <Smartphone className="h-5 w-5" />
                    </span>
                    <span className="rounded-full border border-[#E5B95C]/30 px-3 py-1 text-[11px] font-bold text-[#F4DC8B]">
                      Android 7+ Phone
                    </span>
                  </div>
                  <h3 className="mt-5 text-2xl font-extrabold text-[#F8F6F0]">Phone Sender App</h3>
                  <p className="mt-2 text-sm text-[#B4B0A6]">
                    Obsidian-Gold UI with zero-lag screen mirror, lock-safe video casting, Phone-as-TV-Drive, Private Night audio boost &amp; Voice Remote.
                  </p>
                </div>
                <div className="mt-6 flex flex-wrap gap-3">
                  <a href={PHONE_APK_PATH} download="Castly-Phone.apk" className="flex-1">
                    <ObsidianButton className="w-full">
                      <Download className="h-4 w-4" />
                      <span>Download Phone APK</span>
                    </ObsidianButton>
                  </a>
                  <ObsidianButton variant="glass" onClick={() => openQrFor('phone')}>
                    <QrCode className="h-4 w-4 text-[#E5B95C]" />
                    <span>QR</span>
                  </ObsidianButton>
                </div>
              </div>

              <div className="luxury-glass flex flex-col justify-between rounded-3xl border border-[#2ECC8F]/35 p-7">
                <div>
                  <div className="flex items-center justify-between">
                    <span className="inline-flex h-11 w-11 items-center justify-center rounded-2xl bg-[#2ECC8F]/15 text-[#2ECC8F]">
                      <Laptop className="h-5 w-5" />
                    </span>
                    <span className="rounded-full border border-[#2ECC8F]/40 bg-[#2ECC8F]/10 px-3 py-1 text-[11px] font-bold text-[#2ECC8F]">
                      Windows 10 / 11 (.exe)
                    </span>
                  </div>
                  <h3 className="mt-5 text-2xl font-extrabold text-[#F8F6F0]">Laptop Studio App</h3>
                  <p className="mt-2 text-sm text-[#B4B0A6]">
                    Standalone Windows app for desktop screen &amp; system audio mirroring, local movie casting, Laptop-as-TV-Drive, keyboard typing &amp; APK uploads.
                  </p>
                </div>
                <div className="mt-6 flex flex-wrap gap-3">
                  <a href={LAPTOP_EXE_URL} download="Castly-Laptop.exe" className="flex-1">
                    <ObsidianButton variant="glass" className="w-full">
                      <Download className="h-4 w-4 text-[#2ECC8F]" />
                      <span>Download Windows EXE</span>
                    </ObsidianButton>
                  </a>
                </div>
              </div>

              <div className="luxury-glass flex flex-col justify-between rounded-3xl p-7">
                <div>
                  <div className="flex items-center justify-between">
                    <span className="inline-flex h-11 w-11 items-center justify-center rounded-2xl bg-[#E5B95C]/15 text-[#E5B95C]">
                      <Tv className="h-5 w-5" />
                    </span>
                    <span className="rounded-full border border-[#2ECC8F]/40 bg-[#2ECC8F]/10 px-3 py-1 text-[11px] font-bold text-[#2ECC8F]">
                      Android TV 5+ (Light ~31 MB)
                    </span>
                  </div>
                  <h3 className="mt-5 text-2xl font-extrabold text-[#F8F6F0]">Smart TV Receiver App</h3>
                  <p className="mt-2 text-sm text-[#B4B0A6]">
                    Hardware ExoPlayer &amp; zero-buffer display receiver with Brushed Gold Quick Pair QR, Browser Companion server &amp; standalone installation leaving built-in Miracast safe.
                  </p>
                </div>
                <div className="mt-6 flex flex-wrap gap-3">
                  <a href={TV_APK_PATH} download="Castly-TV.apk" className="flex-1">
                    <ObsidianButton variant="glass" className="w-full">
                      <Download className="h-4 w-4 text-[#E5B95C]" />
                      <span>Download TV APK</span>
                    </ObsidianButton>
                  </a>
                  <ObsidianButton variant="glass" onClick={() => openQrFor('tv')}>
                    <QrCode className="h-4 w-4 text-[#E5B95C]" />
                    <span>QR</span>
                  </ObsidianButton>
                </div>
              </div>
            </div>
          </section>

          {/* 6. FAQ + CREATOR SPOTLIGHT */}
          <section id="faq" className="mx-auto max-w-6xl px-4 py-12 sm:px-6">
            <h2 className="mb-6 text-2xl font-extrabold text-[#F8F6F0] sm:text-3xl">
              Quick Questions &amp; Setup Help
            </h2>
            <ObsidianFaq />
          </section>

          <section id="creator" className="mx-auto max-w-6xl px-4 pt-6 pb-16 sm:px-6">
            <div className="luxury-glass luxury-gold-border flex flex-col items-center justify-between gap-6 rounded-3xl p-8 md:flex-row">
              <div className="flex items-center gap-5">
                <img
                  src="./assets/logo.png"
                  alt="Castly BY RAHUL ROSHIYA Crest"
                  className="h-20 w-20 rounded-2xl border border-[#E5B95C]/50 object-cover shadow-xl"
                />
                <div>
                  <div className="inline-flex items-center gap-1.5 text-xs font-bold tracking-widest text-[#E5B95C] uppercase">
                    <Shield className="h-3.5 w-3.5" />
                    <span>Built Independently</span>
                  </div>
                  <h3 className="mt-1 text-2xl font-extrabold text-[#F8F6F0]">Castly BY RAHUL ROSHIYA</h3>
                  <p className="text-sm text-[#B4B0A6]">
                    Crafted for crisp living-room casting without clutter or third-party ads.
                  </p>
                </div>
              </div>

              <div className="flex flex-wrap items-center gap-3">
                <Magnet magnetStrength={0.28} maxOffset={12}>
                  <a href={INSTAGRAM_URL} target="_blank" rel="noopener noreferrer">
                    <ObsidianButton>
                      <Instagram className="h-4 w-4" />
                      <span>Follow {INSTAGRAM_HANDLE}</span>
                    </ObsidianButton>
                  </a>
                </Magnet>

                <ObsidianButton variant="glass" onClick={() => void handleCopyIg()}>
                  {copiedIg ? (
                    <Check className="h-4 w-4 text-[#2ECC8F]" />
                  ) : (
                    <Copy className="h-4 w-4 text-[#E5B95C]" />
                  )}
                  <span>{copiedIg ? `Copied ${INSTAGRAM_HANDLE}` : `Copy ${INSTAGRAM_HANDLE}`}</span>
                </ObsidianButton>
              </div>
            </div>
          </section>
        </main>

        {/* Sticky Mobile Action Bar */}
        <div className="luxury-glass fixed inset-x-3 bottom-3 z-40 flex items-center justify-between gap-2 rounded-full px-3 py-2 md:hidden">
          <a
            href={PHONE_APK_PATH}
            download="Castly-Phone.apk"
            className="bg-gold-metallic flex-1 rounded-full px-4 py-2 text-center text-xs font-bold text-[#060506]"
          >
            Download APK
          </a>
          <a
            href="#studio"
            className="rounded-full border border-[#E5B95C]/35 bg-[#0B0C10] px-3.5 py-2 text-xs font-semibold text-[#F4DC8B]"
          >
            Web Remote
          </a>
          <button
            type="button"
            onClick={() => openQrFor('phone')}
            aria-label="Scan QR"
            className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-full border border-[#E5B95C]/35 bg-[#0B0C10] text-[#E5B95C]"
          >
            <QrCode className="h-4 w-4" />
          </button>
        </div>

        <QrDownloadModal
          open={qrOpen}
          initialTarget={qrTarget}
          onClose={() => setQrOpen(false)}
        />
      </div>
    </MotionConfig>
  );
}
