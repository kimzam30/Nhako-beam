<script lang="ts">
  import { app, prettyPath } from '../lib/state/app.svelte';
  import { t } from '../lib/copy';
  import { prefs } from '../lib/state/prefs.svelte';
  import Button from '../components/Button.svelte';
  import Icon from '../components/Icon.svelte';
  import PixelBolt from '../components/PixelBolt.svelte';
  import Toggle from '../components/Toggle.svelte';
  import { fileMenu, startAtLogin } from '../lib/shell';

  type Step = 'welcome' | 'name' | 'save';
  const steps: Step[] = ['welcome', 'name', 'save'];
  let index = $state(0);
  const step = $derived<Step>(steps[Math.min(index, steps.length - 1)]!);

  if (!app.selfName) app.selfName = app.isAndroid ? 'My phone' : 'My laptop';

  // Desktop: start at login, on unless they turn it off here. Hidden in a Flatpak sandbox.
  let loginOn = $state(true);
  let canStartAtLogin = $state(!app.isAndroid);
  $effect(() => {
    if (app.native) fileMenu.get().then((m) => (canStartAtLogin = !m.sandboxed), () => {});
  });

  // Prototype Android permission toggles on Step 3
  let nearbyGranted = $state(false);
  let notifyGranted = $state(false);

  // Interactive mascot quips & spring hop
  const quips = ['Tap me! Zero cloud.', 'Straight across!', 'No cloud. No limits.', 'Zero accounts!', 'Fast on Wi-Fi!'];
  let quipIdx = $state(0);
  let hopping = $state(false);
  let cardPop = $state(false);
  let hopTimer: ReturnType<typeof setTimeout> | undefined;
  let popTimer: ReturnType<typeof setTimeout> | undefined;

  function triggerHop() {
    if (prefs.reducedMotion) return;
    hopping = true;
    clearTimeout(hopTimer);
    hopTimer = setTimeout(() => (hopping = false), 240);
  }

  function triggerPop() {
    if (prefs.reducedMotion) return;
    cardPop = true;
    clearTimeout(popTimer);
    popTimer = setTimeout(() => (cardPop = false), 190);
    triggerHop();
  }

  function pokeMascot() {
    quipIdx = (quipIdx + 1) % quips.length;
    triggerHop();
  }

  function pickPreset(name: string) {
    app.selfName = name;
    triggerPop();
  }

  function goTo(target: number) {
    if (target >= steps.length) {
      if (app.native && canStartAtLogin && loginOn) {
        startAtLogin.set(true).catch((e) => console.warn('Could not turn on start at login:', e));
      }
      app.finishOnboarding();
      return;
    }
    index = Math.max(0, Math.min(steps.length - 1, target));
  }

  function go(d: 1 | -1) {
    goTo(index + d);
  }

  // Full-area horizontal pointer swipe across the onboarding viewport
  let viewportEl: HTMLElement | undefined = $state();
  let dragging = $state(false);
  let dragStartX = 0;
  let dragStartY = 0;
  let dragDx = $state(0);
  let dragAxis: 'x' | 'y' | null = null;

  function onPointerDown(e: PointerEvent) {
    const el = e.target as HTMLElement | null;
    if (el?.closest('button, input, label, .mascot-wrap')) return;
    dragging = true;
    dragStartX = e.clientX;
    dragStartY = e.clientY;
    dragDx = 0;
    dragAxis = null;
  }

  function onPointerMove(e: PointerEvent) {
    if (!dragging) return;
    const dx = e.clientX - dragStartX;
    const dy = e.clientY - dragStartY;
    if (dragAxis === null) {
      if (Math.abs(dx) < 8 && Math.abs(dy) < 8) return;
      dragAxis = Math.abs(dx) >= Math.abs(dy) ? 'x' : 'y';
      if (dragAxis === 'y') {
        dragging = false;
        dragDx = 0;
        return;
      }
      try {
        viewportEl?.setPointerCapture(e.pointerId);
      } catch {
        // ignore if pointer is no longer active
      }
    }
    const resist = (index === 0 && dx > 0) || (index === steps.length - 1 && dx < 0) ? 0.28 : 1;
    dragDx = dx * resist;
  }

  function onPointerEnd() {
    if (!dragging) return;
    dragging = false;
    const width = viewportEl?.clientWidth || 360;
    const threshold = width * 0.16;
    const dx = dragDx;
    dragDx = 0;
    dragAxis = null;
    if (dx < -threshold && index < steps.length - 1) go(1);
    else if (dx > threshold && index > 0) go(-1);
  }

  const liveName = $derived(app.selfName.trim() || 'This device');
  const step3Bubble = $derived(
    app.isAndroid ? (nearbyGranted && notifyGranted ? 'All green! Ready!' : nearbyGranted || notifyGranted ? 'Nice! One more.' : 'Almost ready!') : 'Ready when you are!',
  );
  const presets = $derived(app.isAndroid ? ['My phone', 'Work Phone', 'Pocket Beam'] : ['My laptop', 'Work PC', 'Home Desk']);
</script>

<section class="onboarding" class:reduced={prefs.reducedMotion} data-testid="onboarding" data-step={step}>
  <header class="top-bar">
    <div class="slot">
      {#if index > 0}
        <button class="back-btn" type="button" aria-label={t('settings.back')} onclick={() => go(-1)}>
          <Icon name="caret-left" size={18} weight="bold" />
        </button>
      {/if}
    </div>
    <div class="dots" role="tablist" aria-label="Onboarding steps">
      {#each steps as s, i (s)}
        <button
          type="button"
          role="tab"
          class="dot-btn"
          aria-label="Step {i + 1}"
          aria-selected={i === index}
          onclick={() => goTo(i)}
        >
          <span class="dot" class:active={i === index} class:done={i < index}></span>
        </button>
      {/each}
    </div>
    <span class="step-tag">{index + 1}/3</span>
  </header>

  <div
    class="viewport"
    role="presentation"
    bind:this={viewportEl}
    onpointerdown={onPointerDown}
    onpointermove={onPointerMove}
    onpointerup={onPointerEnd}
    onpointercancel={onPointerEnd}
  >
    <div class="slide">
      {#if step === 'welcome'}
        <div class="slide-inner" style:transform={dragging ? `translateX(${dragDx}px)` : undefined}>
          <div class="stage-col">
            <div class="night-stage">
              <svg class="sticker s-moon" width="26" height="26" viewBox="0 0 28 28" fill="none" aria-hidden="true">
                <path d="M19.5 18.2A9.5 9.5 0 0 1 9.8 8.5c0-1.9.55-3.67 1.5-5.15A10.5 10.5 0 1 0 24.65 16.7a9.45 9.45 0 0 1-5.15 1.5Z" fill="#FFD23F" />
              </svg>
              <svg class="sticker s-planet" width="36" height="24" viewBox="0 0 38 26" fill="none" aria-hidden="true">
                <ellipse cx="19" cy="14" rx="17" ry="5" transform="rotate(-14 19 14)" stroke="#FFD23F" stroke-width="2" />
                <circle cx="19" cy="13" r="8" fill="#FF8FA3" />
              </svg>
              <svg class="sticker s-star1" width="11" height="11" viewBox="0 0 12 12" fill="#7DB8FF" aria-hidden="true">
                <path d="M6 0L7.4 4.6L12 6L7.4 7.4L6 12L4.6 7.4L0 6L4.6 4.6Z" />
              </svg>
              <svg class="sticker s-star2" width="9" height="9" viewBox="0 0 12 12" fill="#FFFFFF" aria-hidden="true">
                <path d="M6 0L7.4 4.6L12 6L7.4 7.4L6 12L4.6 7.4L0 6L4.6 4.6Z" />
              </svg>

              <span class="speech">{quips[quipIdx]}</span>

              <button type="button" class="mascot-wrap" class:hop={hopping} aria-label="Tap Beam mascot" onclick={pokeMascot}>
                <span class="spark p1" aria-hidden="true">+</span>
                <span class="spark p2" aria-hidden="true">+</span>
                <span class="spark p3" aria-hidden="true">+</span>
                <PixelBolt size={96} label="" />
              </button>

              <div class="conveyor" aria-hidden="true">
                <div class="belt-track">
                  <span class="file-block fb-gold">photos.zip · 4.2 GB</span>
                  <span class="file-block fb-sky">notes.pdf</span>
                  <span class="file-block fb-coral">clip_4k.mp4</span>
                  <span class="file-block fb-mint">project_v2/</span>
                  <span class="file-block fb-lav">slides.pptx</span>
                  <span class="file-block fb-gold">photos.zip · 4.2 GB</span>
                  <span class="file-block fb-sky">notes.pdf</span>
                  <span class="file-block fb-coral">clip_4k.mp4</span>
                  <span class="file-block fb-mint">project_v2/</span>
                  <span class="file-block fb-lav">slides.pptx</span>
                </div>
              </div>
            </div>
          </div>

          <div class="copy-col">
            <h1 class="title">Beam anything,<br /><span class="sky">straight across.</span></h1>
            <p class="body">Files travel straight between your own devices. No cloud, no account, no size limit.</p>
            <div class="promise-row">
              <div class="promise-card">
                <span class="squircle sq-mint"><Icon name="lock-simple" size={17} weight="bold" /></span>
                <span>Encrypted</span>
              </div>
              <div class="promise-card">
                <span class="squircle sq-gold"><Icon name="lightning" size={17} weight="bold" /></span>
                <span>Full speed</span>
              </div>
              <div class="promise-card">
                <span class="squircle sq-sky"><Icon name="share-network" size={17} weight="bold" /></span>
                <span>Anywhere</span>
              </div>
            </div>
          </div>
        </div>
      {:else if step === 'name'}
        <div class="slide-inner" style:transform={dragging ? `translateX(${dragDx}px)` : undefined}>
          <div class="stage-col">
            <div class="night-stage">
              <svg class="sticker s-star1" width="11" height="11" viewBox="0 0 12 12" fill="#FFD23F" aria-hidden="true">
                <path d="M6 0L7.4 4.6L12 6L7.4 7.4L6 12L4.6 7.4L0 6L4.6 4.6Z" />
              </svg>
              <svg class="sticker s-star2" width="10" height="10" viewBox="0 0 12 12" fill="#7DB8FF" aria-hidden="true">
                <path d="M6 0L7.4 4.6L12 6L7.4 7.4L6 12L4.6 7.4L0 6L4.6 4.6Z" />
              </svg>

              <span class="speech">Hey {liveName}!</span>

              <div class="id-showcase">
                <button type="button" class="mascot-wrap" class:hop={hopping} aria-label="Beam mascot" onclick={triggerPop}>
                  <span class="spark p1" aria-hidden="true">+</span>
                  <span class="spark p2" aria-hidden="true">+</span>
                  <PixelBolt size={74} label="" />
                </button>
                <div class="live-card" class:pop={cardPop}>
                  <div class="live-orb">
                    <Icon name={app.isAndroid ? 'device-mobile' : 'laptop'} size={20} weight="fill" />
                    <span class="live-orb-dot"></span>
                  </div>
                  <div class="live-meta">
                    <div class="live-name">{liveName}</div>
                    <span class="live-pill">Ready · Nearby</span>
                  </div>
                </div>
              </div>
            </div>
          </div>

          <div class="copy-col">
            <h1 class="title">Name <span class="gold">this device</span></h1>
            <p class="body">This is how your other devices spot you on Wi-Fi and in your Circle.</p>
            <div class="name-box">
              <input
                class="input"
                bind:value={app.selfName}
                placeholder={t('onboarding.name.placeholder')}
                maxlength="32"
                data-testid="name-input"
                oninput={triggerPop}
                onkeydown={(e) => e.key === 'Enter' && app.selfName.trim() && go(1)}
              />
              <div class="chips">
                {#each presets as preset (preset)}
                  <button type="button" class="chip" onclick={() => pickPreset(preset)}>{preset}</button>
                {/each}
              </div>
            </div>
          </div>
        </div>
      {:else}
        <div class="slide-inner" style:transform={dragging ? `translateX(${dragDx}px)` : undefined}>
          <div class="stage-col">
            <div class="night-stage compact">
              <svg class="sticker s-moon" width="24" height="24" viewBox="0 0 28 28" fill="none" aria-hidden="true">
                <path d="M19.5 18.2A9.5 9.5 0 0 1 9.8 8.5c0-1.9.55-3.67 1.5-5.15A10.5 10.5 0 1 0 24.65 16.7a9.45 9.45 0 0 1-5.15 1.5Z" fill="#FFD23F" />
              </svg>
              <svg class="sticker s-planet" width="32" height="22" viewBox="0 0 38 26" fill="none" aria-hidden="true">
                <ellipse cx="19" cy="14" rx="17" ry="5" transform="rotate(-14 19 14)" stroke="#FFD23F" stroke-width="2" />
                <circle cx="19" cy="13" r="8" fill="#B7A6FF" />
              </svg>

              <span class="speech">{step3Bubble}</span>

              <button type="button" class="mascot-wrap" class:hop={hopping} aria-label="Beam mascot" onclick={triggerHop}>
                <span class="spark p1" aria-hidden="true">+</span>
                <span class="spark p2" aria-hidden="true">+</span>
                <PixelBolt size={80} label="" />
              </button>

              <div class="skyline" aria-hidden="true">
                <div class="bldg" style="width:34px;height:24px"><span class="win" style="top:6px;left:7px"></span><span class="win" style="top:6px;left:18px"></span></div>
                <div class="bldg" style="width:24px;height:16px"><span class="win" style="top:5px;left:9px"></span></div>
                <div class="bldg" style="width:42px;height:32px"><span class="win" style="top:6px;left:8px"></span><span class="win" style="top:14px;left:22px"></span></div>
                <div class="bldg" style="width:28px;height:20px"><span class="win" style="top:6px;left:10px"></span></div>
                <div class="bldg" style="width:36px;height:28px"><span class="win" style="top:6px;left:8px"></span><span class="win" style="top:6px;left:20px"></span></div>
                <div class="bldg" style="width:28px;height:22px"><span class="win" style="top:6px;left:10px"></span></div>
              </div>
            </div>
          </div>

          <div class="copy-col">
            <h1 class="title">Ready <span class="gold">when you are.</span></h1>
            <div class="setup-list">
              {#if app.isAndroid}
                <div class="setup-card" class:granted={nearbyGranted}>
                  <span class="squircle sq-sky"><Icon name="broadcast" size={17} weight="bold" /></span>
                  <div class="card-copy">
                    <div class="card-title">Find nearby devices</div>
                    <div class="card-hint">Spot your devices on same Wi-Fi, no code</div>
                  </div>
                  <button
                    type="button"
                    class="pill-action"
                    class:done={nearbyGranted}
                    onclick={() => {
                      nearbyGranted = true;
                      triggerHop();
                    }}
                  >
                    {nearbyGranted ? 'Allowed' : t('onboarding.perm.allow')}
                  </button>
                </div>

                <div class="setup-card" class:granted={notifyGranted}>
                  <span class="squircle sq-coral"><Icon name="bell" size={17} weight="bold" /></span>
                  <div class="card-copy">
                    <div class="card-title">Transfer alerts</div>
                    <div class="card-hint">Live progress and silent wake when closed</div>
                  </div>
                  <button
                    type="button"
                    class="pill-action"
                    class:done={notifyGranted}
                    onclick={() => {
                      notifyGranted = true;
                      triggerHop();
                    }}
                  >
                    {notifyGranted ? 'Allowed' : t('onboarding.perm.allow')}
                  </button>
                </div>
              {/if}

              <div class="setup-card granted">
                <span class="squircle sq-mint"><Icon name="folder-open" size={17} weight="bold" /></span>
                <div class="card-copy">
                  <div class="card-title">Save location</div>
                  <div class="card-hint tabular" title={app.saveLocation}>{prettyPath(app.saveLocation)}</div>
                </div>
                {#if !app.isAndroid}
                  <Button variant="ghost" size="sm" testid="onboarding-save-change" onclick={() => app.changeSaveLocation()}>{t('onboarding.save.change')}</Button>
                {/if}
              </div>

              {#if canStartAtLogin}
                <div class="setup-card login-card">
                  <Toggle bind:checked={loginOn} label={t('settings.desktop.startAtLogin')} hint={t('settings.desktop.startAtLogin.hint')} testid="onboarding-login" />
                </div>
              {/if}
            </div>
          </div>
        </div>
      {/if}
    </div>
  </div>

  <footer class="actions">
    <button
      type="button"
      class="cta"
      class:cobalt={step === 'name'}
      data-testid="onboarding-next"
      disabled={step === 'name' && !app.selfName.trim()}
      onclick={() => go(1)}
    >
      {step === 'welcome' ? t('onboarding.welcome.cta') : step === 'save' ? t('onboarding.done.cta') : t('onboarding.name.cta')}
    </button>
    <span class="swipe-hint">
      {step === 'welcome' ? 'Swipe anywhere to continue' : step === 'name' ? 'Swipe left or right anytime' : 'Change anything later in Settings'}
    </span>
  </footer>
</section>

<style>
  .onboarding {
    --night: #111c52;
    --night-deep: #0b133b;
    --gold: #ffd23f;
    --gold-ink: #121418;
    --cobalt: #1a6fe0;
    --sky: #7db8ff;
    --coral: #ff8fa3;
    --mint: #7fd8b0;
    --lav: #b7a6ff;

    min-height: 100%;
    height: 100%;
    display: flex;
    flex-direction: column;
    align-items: center;
    padding: 18px 22px 24px;
    background: var(--color-canvas);
    overflow-y: auto;
    gap: 12px;
  }

  .top-bar {
    width: 100%;
    max-width: 780px;
    display: flex;
    align-items: center;
    justify-content: space-between;
  }
  .slot {
    width: 36px;
    height: 36px;
    display: grid;
    place-items: center;
  }
  .back-btn {
    width: 36px;
    height: 36px;
    border-radius: 999px;
    border: 1px solid var(--color-hairline);
    background: var(--color-surface);
    color: var(--color-text-primary);
    display: grid;
    place-items: center;
    cursor: pointer;
  }
  .back-btn:hover {
    background: var(--color-surface-raised);
  }

  .dots {
    display: flex;
    align-items: center;
    gap: 4px;
  }
  .dot-btn {
    min-width: 24px;
    min-height: 24px;
    padding: 0 4px;
    border: 0;
    background: transparent;
    display: grid;
    place-items: center;
    cursor: pointer;
  }
  .dot {
    display: block;
    height: 7px;
    width: 7px;
    border-radius: 999px;
    background: var(--color-fill-pressed);
    transition: width 300ms cubic-bezier(0.22, 1.18, 0.36, 1), background 200ms;
  }
  .dot.active {
    width: 28px;
    background: var(--gold);
  }
  .dot.done {
    background: var(--sky);
  }
  .step-tag {
    width: 36px;
    text-align: right;
    font-family: var(--font-mono);
    font-size: 11px;
    font-weight: 600;
    color: var(--color-text-tertiary);
  }

  .viewport {
    flex: 1;
    width: 100%;
    max-width: 820px;
    display: flex;
    align-items: center;
    justify-content: center;
    touch-action: pan-y;
    cursor: grab;
  }
  .viewport:active {
    cursor: grabbing;
  }
  .slide {
    width: 100%;
  }
  .slide-inner {
    width: 100%;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 18px;
    transition: transform 260ms cubic-bezier(0.22, 1.18, 0.36, 1);
  }
  .stage-col {
    width: 100%;
    max-width: 380px;
  }
  .copy-col {
    width: 100%;
    max-width: 380px;
    display: flex;
    flex-direction: column;
    align-items: center;
    text-align: center;
    gap: 12px;
  }

  @media (min-width: 720px) {
    .slide-inner {
      flex-direction: row;
      gap: 32px;
      align-items: center;
      justify-content: center;
    }
    .stage-col {
      width: 48%;
      max-width: 380px;
    }
    .copy-col {
      width: 52%;
      max-width: 400px;
      align-items: flex-start;
      text-align: left;
    }
  }

  .title {
    margin: 0;
    font-size: 28px;
    line-height: 1.15;
    font-weight: 800;
    letter-spacing: -0.03em;
    color: var(--color-text-primary);
  }
  .sky {
    color: var(--color-accent-text);
  }
  .gold {
    color: #9a6b00;
  }
  :global(:root[data-theme='dark']) .sky {
    color: var(--sky);
  }
  :global(:root[data-theme='dark']) .gold {
    color: var(--gold);
  }
  .body {
    margin: 0;
    font-size: 14.5px;
    line-height: 1.5;
    color: var(--color-text-secondary);
  }

  /* Midnight-navy showcase card */
  .night-stage {
    position: relative;
    width: 100%;
    height: 248px;
    border-radius: 24px;
    background: var(--night);
    border: 1px solid rgba(125, 184, 255, 0.22);
    overflow: hidden;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
  }
  .night-stage.compact {
    height: 196px;
  }

  .sticker {
    position: absolute;
    pointer-events: none;
    animation: drift 6.5s ease-in-out infinite;
  }
  .s-moon {
    top: 16px;
    left: 20px;
  }
  .s-planet {
    top: 18px;
    right: 18px;
    animation-delay: 1.6s;
  }
  .s-star1 {
    top: 66px;
    left: 52px;
    animation-delay: 0.7s;
  }
  .s-star2 {
    top: 72px;
    right: 50px;
    animation-delay: 2.1s;
  }
  @keyframes drift {
    0%,
    100% {
      transform: translateY(0) rotate(0deg);
    }
    50% {
      transform: translateY(-6px) rotate(4deg);
    }
  }

  .speech {
    position: absolute;
    top: 14px;
    background: #ffffff;
    color: var(--gold-ink);
    font-size: 12px;
    font-weight: 700;
    padding: 5px 11px;
    border-radius: 999px;
    z-index: 4;
  }

  .mascot-wrap {
    position: relative;
    border: 0;
    background: transparent;
    padding: 4px 14px;
    cursor: pointer;
    z-index: 3;
    animation: trophy 3.2s ease-in-out infinite;
    transition: transform 220ms cubic-bezier(0.22, 1.18, 0.36, 1);
  }
  .mascot-wrap.hop {
    animation: none;
    transform: translateY(-14px) scale(1.1, 0.94) rotate(-5deg);
  }
  @keyframes trophy {
    0%,
    100% {
      transform: translateY(0) rotate(-2deg);
    }
    50% {
      transform: translateY(-7px) rotate(3deg);
    }
  }
  .spark {
    position: absolute;
    font-family: var(--font-mono);
    font-weight: 700;
    font-size: 13px;
    pointer-events: none;
  }
  .spark.p1 {
    top: 2px;
    left: 0;
    color: var(--gold);
  }
  .spark.p2 {
    top: 12px;
    right: 0;
    color: #ffffff;
  }
  .spark.p3 {
    bottom: 10px;
    left: 2px;
    color: var(--sky);
    font-size: 11px;
  }

  .conveyor {
    position: absolute;
    bottom: 0;
    left: 0;
    right: 0;
    height: 44px;
    background: var(--night-deep);
    border-top: 1px solid rgba(255, 255, 255, 0.1);
    overflow: hidden;
    display: flex;
    align-items: center;
  }
  .belt-track {
    display: flex;
    align-items: center;
    gap: 10px;
    padding-left: 10px;
    width: max-content;
    animation: belt 14s linear infinite;
  }
  @keyframes belt {
    0% {
      transform: translateX(0);
    }
    100% {
      transform: translateX(-50%);
    }
  }
  .file-block {
    padding: 5px 10px;
    border-radius: 8px;
    font-family: var(--font-mono);
    font-size: 11px;
    font-weight: 600;
    color: var(--gold-ink);
    white-space: nowrap;
  }
  .fb-gold {
    background: var(--gold);
  }
  .fb-sky {
    background: var(--sky);
  }
  .fb-coral {
    background: var(--coral);
  }
  .fb-mint {
    background: var(--mint);
  }
  .fb-lav {
    background: var(--lav);
  }

  .promise-row {
    width: 100%;
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    gap: 8px;
  }
  .promise-card {
    background: var(--color-surface);
    border: 1px solid var(--color-hairline);
    border-radius: 16px;
    padding: 11px 8px;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 7px;
    font-size: 12px;
    font-weight: 600;
    color: var(--color-text-primary);
  }

  .squircle {
    width: 34px;
    height: 34px;
    border-radius: 10px;
    display: grid;
    place-items: center;
    color: var(--gold-ink);
    flex-shrink: 0;
  }
  .sq-gold {
    background: var(--gold);
  }
  .sq-sky {
    background: var(--sky);
  }
  .sq-mint {
    background: var(--mint);
  }
  .sq-coral {
    background: var(--coral);
  }

  .id-showcase {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 0 14px;
    z-index: 3;
  }
  .live-card {
    background: var(--color-surface);
    border: 1px solid var(--color-hairline);
    border-radius: 18px;
    padding: 12px 14px;
    display: flex;
    align-items: center;
    gap: 10px;
    transition: transform 220ms cubic-bezier(0.22, 1.18, 0.36, 1);
  }
  .live-card.pop {
    transform: scale(1.06);
  }
  .live-orb {
    width: 42px;
    height: 42px;
    border-radius: 50%;
    background: var(--cobalt);
    color: #ffffff;
    display: grid;
    place-items: center;
    position: relative;
    flex-shrink: 0;
  }
  .live-orb-dot {
    position: absolute;
    right: -1px;
    bottom: -1px;
    width: 13px;
    height: 13px;
    border-radius: 50%;
    background: var(--mint);
    border: 2.5px solid var(--color-surface);
  }
  .live-meta {
    text-align: left;
  }
  .live-name {
    font-size: 14.5px;
    font-weight: 700;
    color: var(--color-text-primary);
    max-width: 126px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .live-pill {
    display: inline-block;
    margin-top: 3px;
    padding: 2px 7px;
    border-radius: 999px;
    background: var(--color-accent-subtle);
    color: var(--color-accent-text);
    font-size: 11px;
    font-weight: 600;
  }
  :global(:root[data-theme='dark']) .live-pill {
    background: rgba(125, 184, 255, 0.16);
    color: var(--sky);
  }

  .name-box {
    width: 100%;
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  .input {
    width: 100%;
    height: 48px;
    padding: 0 16px;
    border-radius: 14px;
    border: 1.5px solid var(--color-hairline);
    background: var(--color-surface);
    color: var(--color-text-primary);
    font: 700 16px/1.2 var(--font-sans);
    text-align: center;
    outline: none;
  }
  .input:focus {
    border-color: var(--gold);
  }
  .chips {
    display: flex;
    flex-wrap: wrap;
    justify-content: center;
    gap: 7px;
  }
  @media (min-width: 720px) {
    .input {
      text-align: left;
    }
    .chips {
      justify-content: flex-start;
    }
  }
  .chip {
    border: 1px solid var(--color-hairline);
    background: var(--color-surface);
    color: var(--color-text-secondary);
    font-family: var(--font-mono);
    font-size: 11.5px;
    padding: 6px 11px;
    border-radius: 999px;
    cursor: pointer;
  }
  .chip:hover {
    color: var(--color-text-primary);
    background: var(--color-surface-raised);
  }

  .skyline {
    position: absolute;
    bottom: 0;
    left: 0;
    right: 0;
    height: 34px;
    display: flex;
    align-items: flex-end;
    justify-content: space-between;
    padding: 0 12px;
    opacity: 0.75;
    pointer-events: none;
  }
  .bldg {
    background: var(--night-deep);
    position: relative;
  }
  .win {
    position: absolute;
    width: 4px;
    height: 4px;
    background: var(--gold);
    opacity: 0.7;
  }

  .setup-list {
    width: 100%;
    display: flex;
    flex-direction: column;
    gap: 9px;
    text-align: left;
  }
  .setup-card {
    display: flex;
    align-items: center;
    gap: 11px;
    padding: 11px 12px;
    border-radius: 16px;
    background: var(--color-surface);
    border: 1px solid var(--color-hairline);
  }
  .setup-card.granted {
    border-color: rgba(127, 216, 176, 0.38);
  }
  .setup-card.login-card {
    display: block;
    padding: 12px 14px;
  }
  .card-copy {
    flex: 1;
    min-width: 0;
  }
  .card-title {
    font-size: 13.5px;
    font-weight: 700;
    color: var(--color-text-primary);
  }
  .card-hint {
    font-size: 11.5px;
    line-height: 1.35;
    color: var(--color-text-secondary);
    margin-top: 2px;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .pill-action {
    border: 0;
    border-radius: 999px;
    padding: 7px 13px;
    font: 700 12px/1 var(--font-sans);
    background: var(--cobalt);
    color: #ffffff;
    cursor: pointer;
    flex-shrink: 0;
  }
  .pill-action.done {
    background: rgba(127, 216, 176, 0.16);
    color: var(--mint);
    cursor: default;
  }

  .actions {
    width: 100%;
    max-width: 380px;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 8px;
  }
  .cta {
    width: 100%;
    height: 50px;
    border: 0;
    border-radius: 999px;
    background: var(--gold);
    color: var(--gold-ink);
    font: 800 15.5px/1 var(--font-sans);
    cursor: pointer;
    transition: transform 200ms cubic-bezier(0.22, 1.18, 0.36, 1), opacity 160ms;
  }
  .cta.cobalt {
    background: var(--cobalt);
    color: #ffffff;
  }
  .cta:disabled {
    opacity: 0.45;
    cursor: not-allowed;
  }
  .cta:not(:disabled):active {
    transform: scale(0.97);
  }
  .swipe-hint {
    font-size: 11.5px;
    color: var(--color-text-tertiary);
  }

  .reduced .sticker,
  .reduced .mascot-wrap,
  .reduced .belt-track {
    animation: none;
  }
</style>
