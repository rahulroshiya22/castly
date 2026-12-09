(() => {
  const studioStage = document.getElementById('studio-sim');
  const modeButtons = document.querySelectorAll('.mode-btn');
  const btnSimLock = document.getElementById('btnSimLock');
  const lockToggleText = document.getElementById('lockToggleText');
  const lockOverlay = document.getElementById('simLockOverlay');

  const simPhoneSub = document.getElementById('simPhoneSub');
  const simBadge = document.getElementById('simBadge');
  const simKicker = document.getElementById('simKicker');
  const simMediaName = document.getElementById('simMediaName');
  const simMetaLeft = document.getElementById('simPhoneMetaLeft');
  const simMetaRight = document.getElementById('simPhoneMetaRight');
  const lockNotifSub = document.getElementById('lockNotifSub');
  const simBridgeLabel = document.getElementById('simBridgeLabel');
  const simBridgeSub = document.getElementById('simBridgeSub');
  const simTvTelemetry = document.getElementById('simTvTelemetry');
  const simTvTitle = document.getElementById('simTvTitle');
  const simTvDetail = document.getElementById('simTvDetail');
  const simAudioPill = document.getElementById('simAudioPill');

  let locked = false;

  const modes = {
    cast: {
      phoneSub: 'CONNECTED TO SMART TV',
      badge: 'PLAYING',
      kicker: 'PLAYING ON SMART TV',
      name: 'Movie Night.mp4',
      left: '18:42 / 44:10',
      right: 'Smart TV',
      lockSub: 'Still playing smoothly on Smart TV',
      bridge: 'Video Cast Link',
      bridgeSub: 'Phone screen can stay off',
      tvTel: 'SMART TV • PLAYING',
      tvTitle: 'Playing Video on TV',
      tvDetail: 'Keep using your phone or lock the screen without interrupting TV.'
    },
    mirror: {
      phoneSub: 'CONNECTED TO SMART TV',
      badge: 'LIVE',
      kicker: 'SCREEN MIRRORING',
      name: 'Your Phone Screen',
      left: 'Smooth Mode',
      right: 'In Sync',
      lockSub: 'Unlock phone to mirror display',
      bridge: 'Live Display Link',
      bridgeSub: 'Fast & Responsive',
      tvTel: 'SMART TV • LIVE MIRROR',
      tvTitle: 'Instant Screen Sharing',
      tvDetail: 'Automatically adjusts when you rotate movies or games full-screen.'
    },
    hotspot: {
      phoneSub: 'DIRECT HOTSPOT LINK',
      badge: 'FAST',
      kicker: 'NO ROUTER NEEDED',
      name: 'Smart TV',
      left: 'Connected',
      right: 'Strong Signal',
      lockSub: 'Hotspot stays active in background',
      bridge: 'Phone Hotspot Link',
      bridgeSub: 'Connect Anywhere',
      tvTel: 'SMART TV • HOTSPOT READY',
      tvTitle: 'Connected Directly via Hotspot',
      tvDetail: 'Turn on Phone Hotspot, open the app, and tap your TV name.'
    }
  };

  function setMode(key) {
    const m = modes[key] || modes.cast;
    if (studioStage) studioStage.dataset.simMode = key;
    modeButtons.forEach((b) => b.classList.toggle('active', b.dataset.mode === key));
    simPhoneSub.textContent = m.phoneSub;
    simBadge.textContent = m.badge;
    simKicker.textContent = m.kicker;
    simMediaName.textContent = m.name;
    simMetaLeft.textContent = m.left;
    simMetaRight.textContent = m.right;
    lockNotifSub.textContent = m.lockSub;
    simBridgeLabel.textContent = m.bridge;
    simBridgeSub.textContent = m.bridgeSub;
    simTvTelemetry.textContent = m.tvTel;
    simTvTitle.textContent = m.tvTitle;
    simTvDetail.textContent = m.tvDetail;
  }

  modeButtons.forEach((btn) => {
    btn.addEventListener('click', () => setMode(btn.dataset.mode));
  });

  btnSimLock.addEventListener('click', () => {
    locked = !locked;
    lockOverlay.classList.toggle('hidden', !locked);
    lockToggleText.textContent = locked ? 'Phone Locked (Tap to Wake)' : 'Phone Unlocked';
  });

  // Sound Output Matrix
  const audioPills = document.querySelectorAll('.apill');
  const routeTitle = document.getElementById('routeTitle');
  const routeDesc = document.getElementById('routeDesc');
  const nodePhone = document.getElementById('nodePhone');
  const nodeTv = document.getElementById('nodeTv');
  const nodePhoneState = document.getElementById('nodePhoneState');
  const nodeTvState = document.getElementById('nodeTvState');
  const syncSlider = document.getElementById('webSyncSlider');
  const syncVal = document.getElementById('webSyncVal');

  const routeInfo = {
    tv: {
      pill: 'TV',
      tag: 'TV • BIG SCREEN SOUND',
      desc: 'Sound plays directly on your TV speakers while your phone stays quiet and saves battery.',
      phoneActive: false,
      phoneState: 'Quiet',
      tvActive: true,
      tvState: 'Active'
    },
    phone: {
      pill: 'Phone / Earphones',
      tag: 'PHONE • PRIVATE LISTENING',
      desc: 'TV speakers stay muted while sound plays cleanly in your phone or Bluetooth earphones.',
      phoneActive: true,
      phoneState: 'Active',
      tvActive: false,
      tvState: 'Muted'
    },
    both: {
      pill: 'Both',
      tag: 'BOTH • TV & PHONE',
      desc: 'Play sound on your TV and phone at the same time, with live sync adjustment if using earphones.',
      phoneActive: true,
      phoneState: 'Active',
      tvActive: true,
      tvState: 'Active'
    },
    mute: {
      pill: 'Mute',
      tag: 'MUTE • SILENT DISPLAY',
      desc: 'Pause all sound on both TV and phone while keeping the video or screen visible.',
      phoneActive: false,
      phoneState: 'Muted',
      tvActive: false,
      tvState: 'Muted'
    }
  };

  audioPills.forEach((pill) => {
    pill.addEventListener('click', () => {
      const key = pill.dataset.route;
      const r = routeInfo[key];
      if (!r) return;
      audioPills.forEach((p) => p.classList.toggle('active', p === pill));
      routeTitle.textContent = r.tag;
      routeDesc.textContent = r.desc;
      simAudioPill.textContent = r.pill;
      nodePhone.classList.toggle('active', r.phoneActive);
      nodeTv.classList.toggle('active', r.tvActive);
      nodePhoneState.textContent = r.phoneState;
      nodeTvState.textContent = r.tvState;
    });
  });

  syncSlider.addEventListener('input', () => {
    const val = parseInt(syncSlider.value, 10);
    syncVal.textContent = `${val >= 0 ? '+' + val : val} ms`;
  });

  // Mobile Glass Drawer Menu
  const btnMobileMenu = document.getElementById('btnMobileMenu');
  const mobileDrawer = document.getElementById('mobileDrawer');
  const drawerBackdrop = document.getElementById('drawerBackdrop');
  const drawerLinks = document.querySelectorAll('.drawer-link');

  function setDrawerOpen(open) {
    mobileDrawer.classList.toggle('open', open);
    btnMobileMenu.classList.toggle('open', open);
    btnMobileMenu.setAttribute('aria-expanded', open ? 'true' : 'false');
    mobileDrawer.setAttribute('aria-hidden', open ? 'false' : 'true');
  }

  btnMobileMenu.addEventListener('click', () => {
    setDrawerOpen(!mobileDrawer.classList.contains('open'));
  });
  drawerBackdrop.addEventListener('click', () => setDrawerOpen(false));
  drawerLinks.forEach((link) => link.addEventListener('click', () => setDrawerOpen(false)));

  // Scroll Progress + Scroll-Spy Active Nav & Dock
  const progressBar = document.getElementById('scrollProgressBar');
  const navLinks = document.querySelectorAll('.nav-link');
  const dockItems = document.querySelectorAll('.dock-item');
  const spySections = ['studio-sim', 'architecture', 'audio-matrix', 'downloads', 'faq', 'creator']
    .map((id) => document.getElementById(id))
    .filter(Boolean);

  function updateScrollProgress() {
    const doc = document.documentElement;
    const maxScroll = (doc.scrollHeight - window.innerHeight) || 1;
    const pct = Math.min(1, Math.max(0, window.scrollY / maxScroll));
    if (progressBar) progressBar.style.transform = `scaleX(${pct})`;
  }
  window.addEventListener('scroll', updateScrollProgress, { passive: true });
  updateScrollProgress();

  if ('IntersectionObserver' in window) {
    const spyObs = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            const id = entry.target.id;
            navLinks.forEach((a) => a.classList.toggle('active', a.dataset.section === id));
            const dockTarget = (id === 'faq' || id === 'creator') ? 'downloads' : id;
            dockItems.forEach((a) => a.classList.toggle('active', a.dataset.section === dockTarget));
          }
        }
      },
      { rootMargin: '-32% 0px -52% 0px' }
    );
    spySections.forEach((s) => spyObs.observe(s));

    // Reveal animations
    const reveals = document.querySelectorAll('.reveal');
    const revObs = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            entry.target.classList.add('is-visible');
            revObs.unobserve(entry.target);
          }
        }
      },
      { threshold: 0.08 }
    );
    reveals.forEach((el) => revObs.observe(el));
  } else {
    document.querySelectorAll('.reveal').forEach((el) => el.classList.add('is-visible'));
  }

  // Spotlight Hover & Studio 3D Tilt (Desktop Hover Devices Only)
  const canHover = window.matchMedia('(hover: hover)').matches && !window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  if (canHover) {
    document.querySelectorAll('.spotlight-surface').forEach((el) => {
      el.addEventListener('pointermove', (e) => {
        const rect = el.getBoundingClientRect();
        el.style.setProperty('--mx', `${e.clientX - rect.left}px`);
        el.style.setProperty('--my', `${e.clientY - rect.top}px`);
      });
    });

    if (studioStage) {
      studioStage.addEventListener('pointermove', (e) => {
        const r = studioStage.getBoundingClientRect();
        const nx = ((e.clientX - r.left) / r.width) - 0.5;
        const ny = ((e.clientY - r.top) / r.height) - 0.5;
        studioStage.style.transform = `perspective(1100px) rotateY(${(nx * 4).toFixed(2)}deg) rotateX(${(-ny * 4).toFixed(2)}deg)`;
      });
      studioStage.addEventListener('pointerleave', () => {
        studioStage.style.transform = 'perspective(1100px) rotateY(0deg) rotateX(0deg)';
      });
    }
  }

  // FAQ Accordion
  document.querySelectorAll('.faq-q').forEach((btn) => {
    btn.addEventListener('click', () => {
      const item = btn.closest('.faq-item');
      const nowOpen = !item.classList.contains('open');
      document.querySelectorAll('.faq-item').forEach((other) => {
        other.classList.remove('open');
        other.querySelector('.faq-q')?.setAttribute('aria-expanded', 'false');
      });
      if (nowOpen) {
        item.classList.add('open');
        btn.setAttribute('aria-expanded', 'true');
      }
    });
  });

  // QR Modal (Scan on Phone)
  const qrModal = document.getElementById('qrModal');
  const qrBackdrop = document.getElementById('qrBackdrop');
  const btnOpenQrModal = document.getElementById('btnOpenQrModal');
  const btnCloseQrModal = document.getElementById('btnCloseQrModal');
  const qrRenderBox = document.getElementById('qrRenderBox');
  const qrTargetUrl = document.getElementById('qrTargetUrl');
  const qrHostInput = document.getElementById('qrHostInput');
  const qrTabs = document.querySelectorAll('.qr-tab');

  let activeQrTarget = 'phone';
  const defaultHost = (window.location.hostname === 'localhost' || window.location.hostname === '127.0.0.1')
    ? '10.168.188.180:8090'
    : window.location.host;
  if (qrHostInput && defaultHost) qrHostInput.value = defaultHost;

  function renderQr() {
    const rawHost = (qrHostInput?.value || '10.168.188.180:8090').trim().replace(/^https?:\/\//i, '').replace(/\/+$/, '');
    const proto = window.location.protocol === 'https:' ? 'https:' : 'http:';
    const path = activeQrTarget === 'phone'
      ? '/downloads/MirrorByRahul-Phone.apk'
      : activeQrTarget === 'tv'
        ? '/downloads/MirrorByRahul-TV.apk'
        : '/';
    const fullUrl = `${proto}//${rawHost}${path}`;
    qrTargetUrl.textContent = fullUrl;

    if (typeof window.qrcode === 'function') {
      const qr = window.qrcode(0, 'M');
      qr.addData(fullUrl);
      qr.make();
      qrRenderBox.innerHTML = qr.createSvgTag({ scalable: true, margin: 2 });
    } else {
      qrRenderBox.textContent = fullUrl;
    }
  }

  function setQrOpen(open) {
    qrModal.classList.toggle('hidden', !open);
    qrModal.setAttribute('aria-hidden', open ? 'false' : 'true');
    if (open) renderQr();
  }

  btnOpenQrModal?.addEventListener('click', () => setQrOpen(true));
  btnCloseQrModal?.addEventListener('click', () => setQrOpen(false));
  qrBackdrop?.addEventListener('click', () => setQrOpen(false));
  qrHostInput?.addEventListener('input', renderQr);
  qrTabs.forEach((tab) => {
    tab.addEventListener('click', () => {
      activeQrTarget = tab.dataset.qrTarget || 'phone';
      qrTabs.forEach((t) => t.classList.toggle('active', t === tab));
      renderQr();
    });
  });

  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      setDrawerOpen(false);
      setQrOpen(false);
    }
  });

  // Instagram Copy with Checkmark Morph
  const btnCopyIg = document.getElementById('btnWebCopyIg');
  const copyIgText = document.getElementById('copyIgText');
  const copyIgIcon = document.getElementById('copyIgIcon');
  const clipboardSvg = '<rect x="9" y="9" width="11" height="11" rx="2"></rect><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"></path>';
  const checkSvg = '<polyline points="20 6 9 17 4 12"></polyline>';

  btnCopyIg.addEventListener('click', async () => {
    try {
      await navigator.clipboard.writeText('@r0shiya.rahul');
    } catch (_) {}
    copyIgText.textContent = 'Copied @r0shiya.rahul';
    copyIgIcon.innerHTML = checkSvg;
    setTimeout(() => {
      copyIgText.textContent = 'Copy @r0shiya.rahul';
      copyIgIcon.innerHTML = clipboardSvg;
    }, 2000);
  });
})();
