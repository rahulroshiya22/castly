import { useEffect, useState } from 'react';
import { motion } from 'motion/react';
import {
  ArrowDown,
  ArrowLeft,
  ArrowRight,
  ArrowUp,
  BellRing,
  Cast,
  EyeOff,
  Headphones,
  Maximize2,
  Pause,
  Play,
  Radio,
  RotateCcw,
  Speaker,
  Square,
  Tv,
  Volume2,
  VolumeX,
} from 'lucide-react';
import { AUDIO_OPTIONS } from '@/data/siteContent';
import ObsidianButton from './ObsidianButton';

interface TvStatus {
  tvName?: string;
  ip?: string;
  network?: string;
  audioRoute?: number;
  fillMode?: boolean;
  mirrorActive?: boolean;
  privacyActive?: boolean;
  storageFreeMb?: number;
  storageTotalMb?: number;
  ramFreeMb?: number;
  installedBrowsers?: string[];
  cast?: {
    state?: string;
    title?: string;
    posMs?: number;
    durMs?: number;
  };
}

export default function WebCompanionStudio() {
  const [tvIp, setTvIp] = useState<string>(() => {
    if (typeof window === 'undefined') return '10.168.188.246';
    return localStorage.getItem('mirror_tv_ip') || '10.168.188.246';
  });
  const [videoUrl, setVideoUrl] = useState<string>(
    'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4'
  );
  const [connected, setConnected] = useState<boolean>(false);
  const [connecting, setConnecting] = useState<boolean>(false);
  const [tvStatus, setTvStatus] = useState<TvStatus | null>(null);
  const [feedback, setFeedback] = useState<string>(
    'Simulate locally or enter your TV IP on the same Wi-Fi/Hotspot for live browser control.'
  );
  const [audioRoute, setAudioRoute] = useState<number>(0);
  const [privacyOn, setPrivacyOn] = useState<boolean>(false);
  const [fillMode, setFillMode] = useState<boolean>(false);

  const selectedAudio = AUDIO_OPTIONS.find((a) => a.id === audioRoute) ?? AUDIO_OPTIONS[0];
  const isHttpsBlocked =
    typeof window !== 'undefined' && window.location.protocol === 'https:';

  useEffect(() => {
    if (typeof window !== 'undefined' && tvIp.trim()) {
      localStorage.setItem('mirror_tv_ip', tvIp.trim());
    }
  }, [tvIp]);

  async function probeTv(targetIp = tvIp) {
    const clean = targetIp.trim().replace(/^https?:\/\//i, '').replace(/:\d+$/, '');
    if (!clean) return;
    if (isHttpsBlocked) {
      setFeedback(
        'Note: Browser Mixed-Content blocks HTTP LAN control from HTTPS pages. Open via your local LAN HTTP URL or use the Phone APK.'
      );
      setConnected(false);
      return;
    }
    setConnecting(true);
    try {
      const ctrl = new AbortController();
      const timer = setTimeout(() => ctrl.abort(), 2400);
      const res = await fetch(`http://${clean}:8926/status`, { signal: ctrl.signal });
      clearTimeout(timer);
      const data = (await res.json()) as TvStatus;
      setTvStatus(data);
      setConnected(true);
      if (typeof data.audioRoute === 'number') setAudioRoute(data.audioRoute);
      if (typeof data.privacyActive === 'boolean') setPrivacyOn(data.privacyActive);
      if (typeof data.fillMode === 'boolean') setFillMode(data.fillMode);
      setFeedback(`Live Connected to ${data.tvName || clean} (${data.network || 'LAN'})`);
    } catch {
      setConnected(false);
      setFeedback(
        `Could not reach ${clean}:8926 — simulator controls remain active. Open the updated Castly BY RAHUL ROSHIYA TV app on your Wi-Fi or Hotspot.`
      );
    } finally {
      setConnecting(false);
    }
  }

  async function sendTvCommand(payload: Record<string, unknown>, localLabel?: string) {
    const clean = tvIp.trim().replace(/^https?:\/\//i, '').replace(/:\d+$/, '');
    if (!connected || !clean || isHttpsBlocked) {
      if (localLabel) setFeedback(`${localLabel} (Studio preview — connect TV on LAN for live dispatch)`);
      return;
    }
    try {
      const ctrl = new AbortController();
      const timer = setTimeout(() => ctrl.abort(), 2500);
      const res = await fetch(`http://${clean}:8926/cmd`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
        signal: ctrl.signal,
      });
      clearTimeout(timer);
      const data = (await res.json()) as TvStatus;
      setTvStatus(data);
      if (localLabel) setFeedback(`Sent to ${data.tvName || 'TV'}: ${localLabel}`);
    } catch {
      setConnected(false);
      setFeedback('Lost connection to TV — tap Connect TV to reconnect.');
    }
  }

  const handleAudioPick = (id: number) => {
    setAudioRoute(id);
    const label = AUDIO_OPTIONS.find((a) => a.id === id)?.label || 'Audio';
    void sendTvCommand({ cmd: 'audio_route', route: id }, `Audio Output -> ${label}`);
  };

  return (
    <div className="luxury-glass luxury-gold-border rounded-3xl p-6 sm:p-8">
      <div className="flex flex-col gap-5 border-b border-[#E5B95C]/15 pb-6 lg:flex-row lg:items-center lg:justify-between">
        <div>
          <div className="inline-flex items-center gap-2 rounded-full border border-[#E5B95C]/30 bg-[#0B0C10] px-3 py-1 text-[11px] font-bold tracking-wider text-[#F4DC8B] uppercase">
            <Radio className="h-3.5 w-3.5 text-[#E5B95C]" />
            <span>Interactive Audio Matrix &amp; Browser TV Studio</span>
          </div>
          <h3 className="mt-3 text-2xl font-extrabold text-[#F8F6F0] sm:text-3xl">
            Works Right From Your Browser Too
          </h3>
          <p className="mt-1.5 max-w-2xl text-sm text-[#B4B0A6]">{feedback}</p>
        </div>

        {/* Live LAN TV Connector */}
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <div className="flex items-center gap-2 rounded-full border border-[#E5B95C]/30 bg-[#0B0C10] px-3.5 py-2">
            <span
              className={`h-2.5 w-2.5 rounded-full ${
                connected ? 'bg-[#2ECC8F] shadow-[0_0_10px_#2ECC8F]' : 'bg-[#E5B95C]/60'
              }`}
            />
            <input
              type="text"
              value={tvIp}
              onChange={(e) => setTvIp(e.target.value)}
              placeholder="TV IP on LAN (e.g. 10.168.188.246)"
              aria-label="TV IP address on local network"
              className="w-44 bg-transparent font-mono text-xs text-[#F8F6F0] outline-none placeholder:text-[#7B7870]"
            />
          </div>
          <ObsidianButton
            variant={connected ? 'glass' : 'gold'}
            onClick={() => void probeTv()}
            className="py-2.5 text-xs"
          >
            <Tv className="h-4 w-4" />
            <span>{connecting ? 'Connecting…' : connected ? 'Refresh TV' : 'Connect TV'}</span>
          </ObsidianButton>
        </div>
      </div>

      {tvStatus && typeof tvStatus.storageFreeMb === 'number' && (
        <div className="mt-4 flex flex-wrap items-center gap-3 text-xs text-[#D8D4CA]">
          <span className="rounded-full border border-[#E5B95C]/30 bg-[#0B0C10] px-3 py-1">
            TV Storage Free: <strong className="text-[#2ECC8F]">{tvStatus.storageFreeMb} MB</strong>
            {tvStatus.storageTotalMb ? ` / ${tvStatus.storageTotalMb} MB` : ''}
          </span>
          {typeof tvStatus.ramFreeMb === 'number' && (
            <span className="rounded-full border border-[#E5B95C]/20 bg-[#0B0C10] px-3 py-1">
              RAM Free: <strong className="text-[#F4DC8B]">{tvStatus.ramFreeMb} MB</strong>
            </span>
          )}
          <button
            type="button"
            onClick={() =>
              void sendTvCommand(
                { cmd: 'open_browser', url: videoUrl.trim(), browser: 'builtin' },
                'Opened in Ad-Free TV Browser'
              )
            }
            className="cursor-pointer rounded-full border border-[#E5B95C]/40 bg-[#E5B95C]/15 px-3 py-1 font-semibold text-[#F4DC8B]"
          >
            Open in Ad-Free TV Browser
          </button>
        </div>
      )}

      <div className="mt-7 grid grid-cols-1 gap-7 lg:grid-cols-12">
        {/* Left: 4-Way Sound Selector Matrix */}
        <div className="space-y-5 lg:col-span-6">
          <div className="flex items-center justify-between">
            <h4 className="text-sm font-bold tracking-wider text-[#F4DC8B] uppercase">
              1. 4-Way Audio Routing
            </h4>
            <span className="text-xs font-semibold text-[#2ECC8F]">
              {connected ? 'Synced Live' : 'Interactive Preview'}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-2 rounded-2xl border border-[#E5B95C]/20 bg-[#0B0C10] p-1.5 sm:grid-cols-4">
            {AUDIO_OPTIONS.map((opt) => {
              const active = opt.id === audioRoute;
              const Icon =
                opt.id === 0
                  ? Volume2
                  : opt.id === 1
                    ? Speaker
                    : opt.id === 2
                      ? Headphones
                      : VolumeX;
              return (
                <button
                  key={opt.id}
                  type="button"
                  onClick={() => handleAudioPick(opt.id)}
                  className={`relative flex cursor-pointer flex-col items-center justify-center gap-1.5 rounded-xl px-2 py-3 text-xs font-semibold transition-colors ${
                    active ? 'text-[#060506]' : 'text-[#B4B0A6] hover:text-[#F8F6F0]'
                  }`}
                >
                  {active && (
                    <motion.span
                      layoutId="studioAudioPill"
                      className="bg-gold-metallic absolute inset-0 rounded-xl"
                      transition={{ type: 'spring', stiffness: 360, damping: 28 }}
                    />
                  )}
                  <Icon className="relative z-10 h-4 w-4" />
                  <span className="relative z-10">{opt.label}</span>
                </button>
              );
            })}
          </div>

          {/* Live Acoustic Visualization Cards */}
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div
              className={`rounded-2xl border p-4 transition-colors ${
                selectedAudio.tvActive
                  ? 'border-[#2ECC8F]/50 bg-[#101F1A]/50'
                  : 'border-[#E5B95C]/15 bg-[#0B0C10]/70'
              }`}
            >
              <div className="flex items-center justify-between text-xs font-bold">
                <span className="text-[#F8F6F0]">SMART TV SPEAKERS</span>
                <span className={selectedAudio.tvActive ? 'text-[#2ECC8F]' : 'text-[#7B7870]'}>
                  {selectedAudio.tvActive ? 'PLAYING' : 'SILENT'}
                </span>
              </div>
              <p className="mt-2 text-xs text-[#B4B0A6]">
                {selectedAudio.tvActive
                  ? 'Full room audio active on your Smart TV.'
                  : 'TV speakers muted cleanly.'}
              </p>
            </div>
            <div
              className={`rounded-2xl border p-4 transition-colors ${
                selectedAudio.phoneActive
                  ? 'border-[#E5B95C]/50 bg-[#1A160B]/60'
                  : 'border-[#E5B95C]/15 bg-[#0B0C10]/70'
              }`}
            >
              <div className="flex items-center justify-between text-xs font-bold">
                <span className="text-[#F8F6F0]">PHONE / EARBUDS</span>
                <span className={selectedAudio.phoneActive ? 'text-[#E5B95C]' : 'text-[#7B7870]'}>
                  {selectedAudio.phoneActive ? 'PLAYING' : 'OFF'}
                </span>
              </div>
              <p className="mt-2 text-xs text-[#B4B0A6]">
                {selectedAudio.phoneActive
                  ? 'Companion Bluetooth / speaker sound active.'
                  : 'Zero battery used for phone audio.'}
              </p>
            </div>
          </div>
          <p className="text-xs text-[#B4B0A6]">{selectedAudio.detail}</p>
        </div>

        {/* Right: Live Browser URL Caster + Remote */}
        <div className="space-y-5 lg:col-span-6">
          <div className="flex items-center justify-between">
            <h4 className="text-sm font-bold tracking-wider text-[#F4DC8B] uppercase">
              2. Browser Video Link Caster &amp; TV Remote
            </h4>
            {tvStatus?.cast?.state && tvStatus.cast.state !== 'idle' && (
              <span className="rounded-full bg-[#2ECC8F]/15 px-2.5 py-0.5 text-[11px] font-bold text-[#2ECC8F]">
                TV: {tvStatus.cast.state}
              </span>
            )}
          </div>

          <div className="rounded-2xl border border-[#E5B95C]/20 bg-[#0B0C10] p-4">
            <label className="block text-[11px] font-semibold tracking-wider text-[#B4B0A6] uppercase">
              Cast MP4 / M3U8 Stream Straight From Browser
            </label>
            <div className="mt-2 flex flex-col gap-2 sm:flex-row">
              <input
                type="url"
                value={videoUrl}
                onChange={(e) => setVideoUrl(e.target.value)}
                placeholder="https://example.com/movie.m3u8"
                aria-label="Video stream URL to cast to TV"
                className="flex-1 rounded-xl border border-[#E5B95C]/25 bg-[#12131A] px-3.5 py-2.5 text-xs text-[#F8F6F0] outline-none focus:border-[#E5B95C]"
              />
              <ObsidianButton
                onClick={() =>
                  void sendTvCommand(
                    {
                      cmd: 'cast_play',
                      url: videoUrl.trim(),
                      title: 'Web Companion Cast',
                      audioRoute,
                      posMs: 0,
                    },
                    'Casting Video URL'
                  )
                }
                className="px-4 py-2.5 text-xs"
              >
                <Cast className="h-3.5 w-3.5" />
                <span>Play on TV</span>
              </ObsidianButton>
            </div>

            <div className="mt-3 flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() => void sendTvCommand({ cmd: 'cast_resume' }, 'Resume TV Playback')}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-[#E5B95C]/25 bg-[#14161F] px-3 py-1.5 text-xs font-semibold text-[#F8F6F0] hover:border-[#E5B95C]"
              >
                <Play className="h-3.5 w-3.5 text-[#E5B95C]" />
                <span>Resume</span>
              </button>
              <button
                type="button"
                onClick={() => void sendTvCommand({ cmd: 'cast_pause' }, 'Pause TV Playback')}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-[#E5B95C]/25 bg-[#14161F] px-3 py-1.5 text-xs font-semibold text-[#F8F6F0] hover:border-[#E5B95C]"
              >
                <Pause className="h-3.5 w-3.5 text-[#E5B95C]" />
                <span>Pause</span>
              </button>
              <button
                type="button"
                onClick={() => void sendTvCommand({ cmd: 'cast_stop' }, 'Stop Video Cast')}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-[#E05260]/35 bg-[#E05260]/10 px-3 py-1.5 text-xs font-semibold text-[#E05260] hover:border-[#E05260]"
              >
                <Square className="h-3.5 w-3.5" />
                <span>Stop</span>
              </button>
              <button
                type="button"
                onClick={() => void sendTvCommand({ cmd: 'sync_beep' }, 'Sync Beep Triggered')}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-[#E5B95C]/25 bg-[#14161F] px-3 py-1.5 text-xs font-semibold text-[#F4DC8B] hover:border-[#E5B95C]"
              >
                <BellRing className="h-3.5 w-3.5" />
                <span>Sync Beep</span>
              </button>
            </div>
          </div>

          {/* Browser TV Remote Pad */}
          <div className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-[#E5B95C]/20 bg-[#0B0C10] p-4">
            <div className="flex items-center gap-2">
              {[
                { key: 'left', icon: ArrowLeft, label: 'Left' },
                { key: 'up', icon: ArrowUp, label: 'Up' },
                { key: 'ok', icon: Play, label: 'OK' },
                { key: 'down', icon: ArrowDown, label: 'Down' },
                { key: 'right', icon: ArrowRight, label: 'Right' },
                { key: 'back', icon: RotateCcw, label: 'Back' },
              ].map((btn) => {
                const Icon = btn.icon;
                return (
                  <button
                    key={btn.key}
                    type="button"
                    aria-label={`TV ${btn.label}`}
                    onClick={() => void sendTvCommand({ cmd: 'nav', key: btn.key }, `Remote: ${btn.label}`)}
                    className={`flex h-9 w-9 cursor-pointer items-center justify-center rounded-full border transition-colors ${
                      btn.key === 'ok'
                        ? 'border-[#E5B95C] bg-[#E5B95C]/20 text-[#F4DC8B]'
                        : 'border-[#E5B95C]/20 bg-[#14161F] text-[#B4B0A6] hover:border-[#E5B95C] hover:text-[#F8F6F0]'
                    }`}
                  >
                    <Icon className="h-4 w-4" />
                  </button>
                );
              })}
            </div>

            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => {
                  const next = !privacyOn;
                  setPrivacyOn(next);
                  void sendTvCommand({ cmd: 'privacy', enabled: next }, next ? 'Privacy Curtain ON' : 'Privacy Curtain OFF');
                }}
                className={`inline-flex cursor-pointer items-center gap-1.5 rounded-full border px-3 py-1.5 text-xs font-semibold transition-colors ${
                  privacyOn
                    ? 'border-[#E5B95C] bg-[#E5B95C]/20 text-[#F4DC8B]'
                    : 'border-[#E5B95C]/25 bg-[#14161F] text-[#B4B0A6]'
                }`}
              >
                <EyeOff className="h-3.5 w-3.5" />
                <span>{privacyOn ? 'Shield On' : 'Privacy'}</span>
              </button>
              <button
                type="button"
                onClick={() => {
                  const next = !fillMode;
                  setFillMode(next);
                  void sendTvCommand({ cmd: 'aspect', fill: next }, next ? 'TV Screen: Fill' : 'TV Screen: Fit');
                }}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-[#E5B95C]/25 bg-[#14161F] px-3 py-1.5 text-xs font-semibold text-[#F8F6F0] hover:border-[#E5B95C]"
              >
                <Maximize2 className="h-3.5 w-3.5 text-[#E5B95C]" />
                <span>{fillMode ? 'Fill' : 'Fit'}</span>
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
