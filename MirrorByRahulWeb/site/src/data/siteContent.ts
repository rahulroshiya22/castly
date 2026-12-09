export type CastModeKey = 'cast' | 'mirror' | 'hotspot';

export interface ModePreviewSpec {
  key: CastModeKey;
  label: string;
  tag: string;
  title: string;
  summary: string;
  phoneBadge: string;
  tvBadge: string;
  highlight: string;
}

export const MODE_SPECS: Record<CastModeKey, ModePreviewSpec> = {
  cast: {
    key: 'cast',
    label: 'Lock-Safe Video Cast',
    tag: 'CINEMA MODE',
    title: 'Lock Your Phone. Keep Watching.',
    summary:
      'Pick any gallery movie or video link and hand it directly to your Smart TV. Turn your phone screen off or open WhatsApp with zero playback glitches.',
    phoneBadge: 'Screen Off Safe',
    tvBadge: 'TV Playing Native',
    highlight: 'Zero Battery Drain on Phone',
  },
  mirror: {
    key: 'mirror',
    label: 'Instant Screen Mirror',
    tag: 'LIVE DISPLAY',
    title: 'Real-Time Full Screen Mirroring',
    summary:
      'Mirror apps, photos, presentations, or vertical reels cleanly onto the big screen with auto-rotation between portrait and landscape cinema.',
    phoneBadge: 'Live Capture',
    tvBadge: 'Full Screen Auto-Fit',
    highlight: 'Crystal Audio Sync',
  },
  hotspot: {
    key: 'hotspot',
    label: '1-Phone Direct Hotspot',
    tag: 'NO ROUTER NEEDED',
    title: 'Connect Anywhere Without Wi-Fi',
    summary:
      'Turn on your phone Personal Hotspot, connect your TV directly, and tap your TV name. Works in any hotel, classroom, or living room.',
    phoneBadge: 'Direct Signal',
    tvBadge: 'Instant Pair',
    highlight: 'No Third Device Required',
  },
};

export interface AudioOptionSpec {
  id: number;
  label: string;
  shortDesc: string;
  detail: string;
  phoneActive: boolean;
  tvActive: boolean;
}

export const AUDIO_OPTIONS: AudioOptionSpec[] = [
  {
    id: 0,
    label: 'Both Devices',
    shortDesc: 'Room Surround Sync',
    detail: 'Hear movies through TV speakers AND phone simultaneously with lip-sync calibration.',
    phoneActive: true,
    tvActive: true,
  },
  {
    id: 1,
    label: 'TV Only',
    shortDesc: 'Pure Home Cinema',
    detail: 'All sound comes through your Smart TV while your phone stays quiet and ready to lock.',
    phoneActive: false,
    tvActive: true,
  },
  {
    id: 2,
    label: 'Phone Only',
    shortDesc: 'Late-Night Earbuds Mode',
    detail: 'Keep the TV screen full-size and quiet while listening privately via phone or Bluetooth earphones.',
    phoneActive: true,
    tvActive: false,
  },
  {
    id: 3,
    label: 'Mute All',
    shortDesc: 'Silent Visual Display',
    detail: 'Keep silent ambient visuals or presentations on the big screen without disturbing anyone.',
    phoneActive: false,
    tvActive: false,
  },
];

export interface FeatureBentoItem {
  id: string;
  title: string;
  subtitle: string;
  badge: string;
  description: string;
  bullets: string[];
}

export const BENTO_FEATURES: FeatureBentoItem[] = [
  {
    id: 'tvtouch',
    title: 'TV Screen in Phone (0% Lag Touch)',
    subtitle: 'View TV live & tap/swipe from Phone',
    badge: 'Two-Way',
    description:
      'Stream your Smart TV display back to your phone and touch icons, browsers, and menus right on your phone screen with zero TV remote clicks.',
    bullets: [
      'Real-time hardware H.264 TV-to-Phone screen view',
      'Tap, swipe scroll, Back, Home & type with Phone Keyboard',
      'Permission-guided Android capture + Accessibility control',
    ],
  },
  {
    id: 'browser',
    title: 'Built-In Ad-Free TV Browser & Brave',
    subtitle: 'Open sites on TV or switch Brave / Chrome',
    badge: 'Ad-Shield',
    description:
      'Browse ad-free right inside Castly BY RAHUL ROSHIYA TV Browser or launch Brave and Chrome directly from your phone. Downloads save straight onto TV with live storage protection.',
    bullets: [
      'Integrated Ad-Shield Engine blocks popups & ad trackers',
      'Switch Built-in Ad-Free, Brave, or Chrome via Phone',
      'Smart Guard warns before large video downloads fill TV space',
    ],
  },
  {
    id: 'quicksend',
    title: 'Quick Send APKs, Photos & Tools',
    subtitle: 'Drop files straight from Phone to TV storage',
    badge: 'Fast Transfer',
    description:
      'Send Android APK tools, high-res photo slideshows, or ZIP files over local Wi-Fi or Hotspot directly to your TV while checking free TV storage beforehand.',
    bullets: [
      'One-tap APK upload + native TV install prompt',
      'Live TV Free Space & RAM gauge shown before every send',
      'Full-screen TV photo & media viewer built in',
    ],
  },
  {
    id: 'lockcast',
    title: 'Lock-Screen Safe Video Cast',
    subtitle: 'Hand off movies and lock your phone',
    badge: 'Lock Safe',
    description:
      'Pick any video from your gallery or share a web stream straight to Castly BY RAHUL ROSHIYA. Once playback starts on TV, lock your phone completely or message friends uninterrupted.',
    bullets: [
      'Supports gallery videos & direct MP4 / M3U8 links',
      'Live timeline scrub, +10s / -10s, Sleep Timer & Up Next queue',
      'OLED Blackout Shield saves phone battery even while mirroring',
    ],
  },
  {
    id: 'hotspot',
    title: '1-Phone Hotspot & Web Companion',
    subtitle: 'No router needed — Phone App + Browser Portal',
    badge: 'Everywhere',
    description:
      'Use Home Wi-Fi, 1-Phone Mobile Hotspot, or open this Website Companion from any browser to control TV playback, sound, and browser links effortlessly.',
    bullets: [
      '4-Way Audio Split: TV Only, Phone Only, Both, or Mute',
      'Built-in TV Launcher dock inside the Phone App',
      'Saves TV nicknames cleanly — zero confusing IP clutter',
    ],
  },
  {
    id: 'separate',
    title: 'Built-In TV Miracast Safe',
    subtitle: 'Standalone app — never touches system apps',
    badge: 'Safe',
    description:
      'Castly BY RAHUL ROSHIYA installs completely side-by-side with your Smart TV built-in Miracast app and tunes bitrates cleanly for light Android 9 TV hardware.',
    bullets: [
      'Light memory footprint tuned for 512 MB TV boxes',
      'Hardware-accelerated display & video pipeline',
      'Built-in TV Miracast stays untouched and launchable',
    ],
  },
];

export const SHOWCASE_VISUALS = [
  {
    src: './assets/showcase/hero-stage.jpg',
    tag: 'STUDIO CINEMA',
    title: 'Zero-Buffer Wireless Screen & Audio Cast',
    desc: 'Pair over Home Wi-Fi or 1-Phone Hotspot with flexible Both / TV / Phone sound splitting.',
  },
  {
    src: './assets/showcase/touch-mirror.jpg',
    tag: 'TOUCH TV IN PHONE',
    title: 'See TV Live & Control Every Tap From Phone',
    desc: 'Open TV apps, scroll websites, and type with your phone keyboard without reaching for a TV remote.',
  },
  {
    src: './assets/showcase/quick-send.jpg',
    tag: 'QUICK SEND & TV BROWSER',
    title: 'Ad-Free Browsing, Brave Switcher & Fast APK Transfer',
    desc: 'Check live TV storage space first, browse without ads, and push APKs, photos, or tools straight to TV.',
  },
];

export interface SetupStepItem {
  step: string;
  title: string;
  caption: string;
  detail: string;
}

export const SETUP_STEPS: SetupStepItem[] = [
  {
    step: '01',
    title: 'Join Same Wi-Fi or Phone Hotspot',
    caption: 'Home router or 1-phone direct hotspot — both work effortlessly.',
    detail: 'No internet required for local gallery videos or screen mirroring. Just put phone and TV on one wireless link.',
  },
  {
    step: '02',
    title: 'Open Castly BY RAHUL ROSHIYA on Your TV',
    caption: 'Your Smart TV greets you with a clean Room Name & Quick Pair QR.',
    detail: 'Scan the champagne-gold Quick Pair QR once with your phone camera, or simply tap Find TV to pair by TV name.',
  },
  {
    step: '03',
    title: 'Cast Videos, Mirror, or Use Web Remote',
    caption: 'Pick Phone Screen Mirror, Lock-Safe Movie Cast, or Browser Remote.',
    detail: 'Choose TV Only, Phone Only, Both Devices, or Mute Anytime — right from your phone or web browser.',
  },
];

export const FAQ_ITEMS = [
  {
    q: 'Does Castly BY RAHUL ROSHIYA replace or modify my TV built-in Miracast?',
    a: 'No. Both Phone and TV apps install under their own standalone package identity, leaving your TV built-in Miracast completely untouched as a separate app.',
  },
  {
    q: 'Do I need home Wi-Fi broadband for this to work?',
    a: 'Not at all. Turn on Mobile Hotspot on your phone, connect your TV to that hotspot, and you can mirror your screen and cast offline videos straight from phone storage anywhere.',
  },
  {
    q: 'Can I turn my phone screen off while watching a movie on TV?',
    a: 'Yes! Use Video Cast (inside the Phone app or right here in the Web Companion). Playback runs natively on the TV so you can lock your phone completely with zero lag.',
  },
  {
    q: 'How does the Browser Companion work without installing an APK on a laptop?',
    a: 'When your laptop or phone is connected to the same Wi-Fi or Hotspot as the updated Castly BY RAHUL ROSHIYA TV app, simply enter your TV IP inside the Web Companion Studio below to cast links, change TV audio, or click TV buttons directly.',
  },
];

export const INSTAGRAM_HANDLE = '@r0shiya.rahul';
export const INSTAGRAM_URL = 'https://www.instagram.com/r0shiya.rahul/';
export const PHONE_APK_PATH = './downloads/Castly-Phone.apk';
export const TV_APK_PATH = './downloads/Castly-TV.apk';
export const LAPTOP_EXE_URL = 'https://github.com/rahulroshiya22/castly/releases/latest/download/Castly-Laptop.exe';
