<script lang="ts">
  // Approved Tab 1 Compact UI: two-zone Blip-grade layout.
  // Upper zone: "Send directly" + "Select" pill + horizontal 56px device rail + "Use code" + ghost slots.
  // Lower zone: "Transfers" feed with inline multi-send pill, swipeable Temporary Staging tray + Lightbox,
  // active beams, or bare floating Beam mascot empty state.
  import { app } from '../lib/state/app.svelte';
  import { MAX_DEVICES, type ActivityItem } from '../lib/state/groups';
  import { prefs } from '../lib/state/prefs.svelte';
  import { t } from '../lib/copy';
  import { formatBytes, isLink, textPreview } from '../lib/format';
  import type { Device, FileItem } from '../lib/engine/types';
  import { springIn, quickOut, springFlip } from '../lib/motion/transitions';
  import Icon from './Icon.svelte';
  import PixelBolt from './PixelBolt.svelte';
  import TransferCard from './TransferCard.svelte';
  import GroupCard from './GroupCard.svelte';

  interface Props {
    selectedIds: string[];
    selecting: boolean;
    transfers: ActivityItem[];
    onpick: (deviceId: string) => void;
    onsendselected: () => void;
    onaddfiles: () => void;
  }

  let {
    selectedIds = $bindable([]),
    selecting = $bindable(false),
    transfers,
    onpick,
    onsendselected,
    onaddfiles,
  }: Props = $props();

  const kindIcon: Record<Device['kind'], string> = {
    phone: 'device-mobile',
    tablet: 'device-tablet',
    desktop: 'desktop-tower',
    laptop: 'laptop',
  };

  let previewFile = $state<FileItem | null>(null);
  const selectedSet = $derived(new Set(selectedIds));
  const staging = $derived(app.staged.length > 0 || app.stagedText !== null);
  const stagedBytes = $derived(app.staged.reduce((n, f) => n + f.size, 0));

  const orderedDevices = $derived.by(() => {
    const live = app.radarDevices;
    if (!prefs.bubbleOrder.length) return live;
    const byId = new Map(live.map((d) => [d.id, d]));
    const out: Device[] = [];
    const seen = new Set<string>();
    for (const id of prefs.bubbleOrder) {
      const d = byId.get(id);
      if (d && !seen.has(id)) {
        out.push(d);
        seen.add(id);
      }
    }
    for (const d of live) {
      if (!seen.has(d.id)) {
        out.push(d);
        seen.add(d.id);
      }
    }
    return out;
  });

  const sendableCount = $derived(orderedDevices.filter((d) => d.reachable || d.wakeable).length);
  const ghostCount = $derived(app.layout === 'compact' ? 1 : 6);

  $effect(() => {
    if (!selectedIds.length) return;
    const valid = selectedIds.filter((id) => {
      const d = app.device(id);
      return !!d && (d.reachable || d.wakeable);
    });
    if (valid.length !== selectedIds.length) selectedIds = valid;
  });

  $effect(() => {
    if (selecting && sendableCount < 2) {
      selecting = false;
      selectedIds = [];
    }
  });

  function toggleSelectMode() {
    selecting = !selecting;
    if (!selecting) selectedIds = [];
  }

  function handleDeviceClick(d: Device) {
    if (!d.reachable && !d.wakeable) return;
    if (selecting) {
      if (selectedSet.has(d.id)) {
        selectedIds = selectedIds.filter((id) => id !== d.id);
      } else if (selectedIds.length >= MAX_DEVICES) {
        app.toast(t('send.many.max', { count: MAX_DEVICES }), 'warning');
      } else {
        selectedIds = [...selectedIds, d.id];
      }
      return;
    }
    onpick(d.id);
  }

  function handleDeviceMenu(e: MouseEvent, d: Device) {
    e.preventDefault();
    app.sheet = { kind: 'device', deviceId: d.id };
  }

  // Register device circles with app.orbEls so OS file drag-and-drop magnet-snaps to them.
  function registerOrb(node: HTMLElement, id: string) {
    app.orbEls.set(id, node);
    return {
      update(next: string) {
        if (next !== id) {
          app.orbEls.delete(id);
          id = next;
          app.orbEls.set(id, node);
        }
      },
      destroy() {
        if (app.orbEls.get(id) === node) app.orbEls.delete(id);
      },
    };
  }

  let pressTimer: ReturnType<typeof setTimeout> | null = null;
  let pressAt: { x: number; y: number } | null = null;
  let longPressed = false;

  $effect(() => () => {
    if (pressTimer) {
      clearTimeout(pressTimer);
      pressTimer = null;
    }
  });

  function devicePointerDown(e: PointerEvent, d: Device) {
    if (e.pointerType === 'mouse') return;
    longPressed = false;
    pressAt = { x: e.clientX, y: e.clientY };
    if (pressTimer) clearTimeout(pressTimer);
    pressTimer = setTimeout(() => {
      longPressed = true;
      pressTimer = null;
      app.sheet = { kind: 'device', deviceId: d.id };
    }, 500);
  }
  function devicePointerMove(e: PointerEvent) {
    if (pressTimer && pressAt && Math.hypot(e.clientX - pressAt.x, e.clientY - pressAt.y) > 8) {
      clearTimeout(pressTimer);
      pressTimer = null;
    }
  }
  function devicePointerEnd() {
    if (pressTimer) {
      clearTimeout(pressTimer);
      pressTimer = null;
    }
  }

  function deviceState(d: Device): string {
    if (app.drag?.snappedId === d.id) return 'snapped';
    const tr = app.activeTransfers.find((t) => t.deviceId === d.id);
    if (tr?.status === 'waiting') return 'waiting';
    if (!d.reachable && !d.wakeable) return 'offline';
    return 'idle';
  }

  function fileBadge(file: FileItem): string {
    const dot = file.name.lastIndexOf('.');
    if (dot > 0 && dot < file.name.length - 1) {
      return file.name.slice(dot + 1).toUpperCase().slice(0, 4);
    }
    if (file.mime.startsWith('image/')) return 'IMG';
    if (file.mime.startsWith('video/')) return 'VID';
    if (file.mime.startsWith('audio/')) return 'AUD';
    if (file.mime === 'application/pdf') return 'PDF';
    return 'FILE';
  }

  function fileIcon(file: FileItem): string {
    if (file.mime.startsWith('image/')) return 'image';
    if (file.mime.startsWith('video/')) return 'video-camera';
    if (file.mime.startsWith('audio/')) return 'music-note';
    if (file.mime === 'application/pdf') return 'file-pdf';
    if (file.mime.includes('zip') || file.mime.includes('archive')) return 'file-zip';
    return 'file';
  }
</script>

<div class="compact-stage" data-testid="simple-stage">
  <!-- UPPER ZONE: Vibrant Device Rail (Soft shadow separation, zero hard border line) -->
  <section class="rail-zone" aria-label="Send directly">
    <div class="rail-head">
      <span class="rail-label">Send directly</span>
      {#if sendableCount >= 2}
        <button
          type="button"
          class="select-btn"
          class:active={selecting}
          data-testid="simple-select-toggle"
          onclick={toggleSelectMode}
        >
          {selecting ? 'Done' : 'Select'}
        </button>
      {/if}
    </div>

    <div class="device-rail" data-testid="radar">
      {#each orderedDevices as d (d.id)}
        {@const selected = selectedSet.has(d.id)}
        {@const canSend = d.reachable || d.wakeable}
        {@const state = deviceState(d)}
        {@const tag = d.trusted ? t('stage.circle') : t('transfer.route.nearby')}
        <button
          type="button"
          class="dev-item"
          class:selected
          class:dim={!canSend}
          class:snapped={state === 'snapped'}
          use:registerOrb={d.id}
          data-drop-device={d.id}
          data-state={state}
          data-trusted={d.trusted ? 'true' : 'false'}
          data-testid="orb-{d.id}"
          onclick={() => {
            if (longPressed) {
              longPressed = false;
              return;
            }
            handleDeviceClick(d);
          }}
          oncontextmenu={(e) => handleDeviceMenu(e, d)}
          onpointerdown={(e) => devicePointerDown(e, d)}
          onpointermove={devicePointerMove}
          onpointerup={devicePointerEnd}
          onpointercancel={devicePointerEnd}
        >
          <span class="dev-circle" class:nearby={!d.trusted}>
            <Icon name={kindIcon[d.kind]} size={24} weight="bold" />
            {#if selected}
              <span class="check-pill" aria-hidden="true">
                <Icon name="check" size={12} weight="bold" />
              </span>
            {/if}
          </span>
          <span class="dev-name">{d.name}</span>
          <span class="dev-tag" class:circle={d.trusted}>{tag}</span>
        </button>
      {/each}

      <button
        type="button"
        class="dev-item"
        data-testid="rail-use-code"
        onclick={() => { app.sheet = { kind: 'showCode' }; }}
      >
        <span class="dev-circle code-btn">
          <Icon name="qr-code" size={24} weight="bold" />
        </span>
        <span class="dev-name">Use code</span>
      </button>

      {#each Array(ghostCount) as _, i (i)}
        <span class="ghost-slot" aria-hidden="true"></span>
      {/each}
    </div>
  </section>

  <!-- LOWER ZONE: Transfers Feed, Multi-Send Pill, Swipeable Staging Tray, or Bare Floating Mascot -->
  <section class="feed-zone">
    {#if selecting && selectedIds.length > 0}
      <div class="multi-inline" in:springIn={{ y: -8 }} out:quickOut={{ y: -6 }} data-testid="multi-inline">
        <span>{selectedIds.length} selected</span>
        <button type="button" onclick={onsendselected}>Send</button>
      </div>
    {/if}

    {#if staging}
      <div class="staging-section" in:springIn={{ y: -12 }} out:quickOut={{ y: -8 }} data-testid="staged-tray">
        <div class="staging-top">
          <strong>
            <PixelBolt size={18} label="" />
            Ready to send
            <span class="pill">
              {#if app.stagedText !== null}
                {t(isLink(app.stagedText) ? 'staged.link' : 'staged.text')}
              {:else}
                {app.staged.length} {app.staged.length === 1 ? 'item' : 'items'} · {formatBytes(stagedBytes)}
              {/if}
            </span>
          </strong>
          <button type="button" class="feed-link" data-testid="clear-staged" onclick={() => app.clearStaged()}>
            {t('send.clear')}
          </button>
        </div>

        {#if app.stagedText !== null}
          <div class="staged-text-box" data-testid="staged-title">{textPreview(app.stagedText)}</div>
        {:else}
          <div class="preview-strip">
            {#each app.staged as f (f.id)}
              <div class="preview-card">
                <button
                  type="button"
                  class="preview-open"
                  onclick={() => (previewFile = f)}
                >
                  <div class="preview-visual">
                    {#if f.thumb}
                      <img src={f.thumb} alt={f.name} />
                      {#if f.mime.startsWith('video/')}
                        <span class="play-badge" aria-hidden="true"><Icon name="play" size={12} weight="fill" /></span>
                      {/if}
                    {:else}
                      <Icon name={fileIcon(f)} size={28} weight="duotone" />
                    {/if}
                    <span class="preview-badge">{fileBadge(f)}</span>
                  </div>
                  <div class="preview-info">
                    <div class="preview-name">{f.name}</div>
                    <div class="preview-size">{formatBytes(f.size)}</div>
                  </div>
                </button>
                <button
                  type="button"
                  class="preview-rm"
                  aria-label="Remove {f.name}"
                  onclick={() => app.removeStaged(f.id)}
                >×</button>
              </div>
            {/each}
          </div>
        {/if}

        <div class="staging-foot">
          <span>{app.stagedText !== null ? 'Tap a device above to send' : 'Swipe tray · Tap any file to preview'}</span>
          {#if app.stagedText === null}
            <button type="button" class="feed-link" onclick={onaddfiles}>+ Add</button>
          {/if}
        </div>
      </div>
    {/if}

    {#if transfers.length > 0}
      <div class="feed-title-row">
        <span class="feed-title">Active Beams</span>
        <button type="button" class="feed-link" onclick={() => app.navigate('history')}>{t('history.title')}</button>
      </div>
      <div class="tx-list">
        {#each transfers as item (item.kind === 'group' ? item.id : item.transfer.id)}
          <div animate:springFlip in:springIn={{ y: 16 }} out:quickOut={{ y: 8 }}>
            {#if item.kind === 'group'}
              <GroupCard id={item.id} transfers={item.transfers} />
            {:else}
              <TransferCard transfer={item.transfer} ondetails={() => (app.sheet = { kind: 'transfer', id: item.transfer.id })} />
            {/if}
          </div>
        {/each}
      </div>
    {:else if !staging}
      <div class="feed-title-row">
        <span class="feed-title">Transfers</span>
      </div>
      <div class="empty-box" data-testid="simple-empty">
        <div class="mascot-bare">
          <PixelBolt size={148} glow status="idle" label="Beam" />
        </div>
        <h3>Ready to receive</h3>
        <p>Tap a device above or drop files.</p>
      </div>
    {/if}
  </section>

  <!-- Tap-to-Preview Lightbox -->
  {#if previewFile}
    {@const active = previewFile}
    <div
      class="file-lightbox"
      role="dialog"
      aria-modal="true"
      aria-label={active.name}
      tabindex="-1"
      onclick={() => (previewFile = null)}
      onkeydown={(e) => e.key === 'Escape' && (previewFile = null)}
    >
      <div class="lb-head">
        <strong>{active.name}</strong>
        <button type="button" class="lb-close" aria-label="Close preview" onclick={() => (previewFile = null)}>×</button>
      </div>
      <div class="lb-body">
        {#if active.thumb}
          <img src={active.thumb} alt={active.name} />
        {:else}
          <div class="lb-fallback">
            <Icon name={fileIcon(active)} size={56} weight="duotone" />
            <span>{fileBadge(active)}</span>
          </div>
        {/if}
      </div>
      <div class="lb-meta">{fileBadge(active)} · {formatBytes(active.size)}</div>
    </div>
  {/if}
</div>

<style>
  .compact-stage {
    flex: 1;
    min-height: 0;
    display: flex;
    flex-direction: column;
    position: relative;
    overflow: hidden;
  }

  /* Upper Zone: Seamless OLED Device Rail (Blip proportions + locked-width Select button) */
  .rail-zone {
    background: var(--color-canvas);
    border-bottom: 1px solid var(--color-separator);
    padding: 8px 24px 20px;
    position: relative;
    z-index: 3;
    flex-shrink: 0;
  }
  :global([data-theme='light']) .rail-zone {
    background: var(--color-surface);
    box-shadow: 0 8px 22px rgba(15, 23, 42, 0.06);
  }
  .rail-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 14px;
  }
  .rail-label {
    font-size: 15px;
    font-weight: 650;
    color: var(--color-accent-text);
  }
  .select-btn {
    min-width: 74px;
    height: 30px;
    border: 0;
    background: color-mix(in srgb, var(--color-accent) 16%, transparent);
    color: var(--color-accent-text);
    font-size: 12.5px;
    font-weight: 700;
    padding: 0 14px;
    border-radius: 999px;
    cursor: pointer;
    display: inline-grid;
    place-items: center;
    transition: background-color 140ms ease, color 140ms ease;
  }
  .select-btn.active {
    background: var(--color-accent);
    color: #fff;
  }
  .device-rail {
    display: flex;
    align-items: flex-start;
    gap: 18px;
    overflow-x: auto;
    padding: 6px 4px 4px;
    scrollbar-width: none;
  }
  .device-rail::-webkit-scrollbar {
    display: none;
  }
  .dev-item {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 7px;
    width: 82px;
    flex-shrink: 0;
    cursor: pointer;
    border: 0;
    padding: 0;
    background: transparent;
    color: var(--color-text-primary);
    transition: transform 150ms ease;
  }
  .dev-item:hover {
    transform: translateY(-2px);
  }
  .dev-item.dim .dev-circle {
    opacity: 0.48;
  }
  .dev-item.dim .dev-name,
  .dev-item.dim .dev-tag {
    color: var(--color-text-secondary);
  }
  .dev-circle {
    width: 64px;
    height: 64px;
    border-radius: 50%;
    position: relative;
    display: grid;
    place-items: center;
    color: #fff;
    background: linear-gradient(145deg, #429bff, #1a6fe0);
    box-shadow: 0 8px 18px rgba(47, 143, 255, 0.28);
  }
  .dev-circle.nearby {
    background: linear-gradient(145deg, #22c997, #059669);
    box-shadow: 0 8px 18px rgba(16, 185, 129, 0.24);
  }
  .dev-circle.code-btn {
    background: var(--color-surface-sunken);
    color: var(--color-accent-text);
    box-shadow: none;
  }
  .dev-item.selected .dev-circle {
    box-shadow: 0 0 0 3px var(--color-surface), 0 0 0 5.5px #ffd447, 0 8px 20px rgba(255, 212, 71, 0.26);
  }
  .check-pill {
    position: absolute;
    right: -2px;
    bottom: -2px;
    width: 22px;
    height: 22px;
    border-radius: 50%;
    background: #ffd447;
    color: #151209;
    border: 2.5px solid var(--color-surface);
    display: grid;
    place-items: center;
  }
  .dev-name {
    font-size: 13px;
    font-weight: 550;
    max-width: 82px;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .dev-tag {
    font-size: 11px;
    font-weight: 600;
    color: var(--color-text-secondary);
    margin-top: -4px;
  }
  .dev-tag.circle {
    color: var(--color-accent-text);
  }
  .ghost-slot {
    width: 64px;
    height: 64px;
    border-radius: 50%;
    background: color-mix(in srgb, var(--color-fill) 42%, transparent);
    flex-shrink: 0;
  }

  /* Lower Feed */
  .feed-zone {
    flex: 1;
    min-height: 0;
    background: var(--color-canvas);
    padding: 22px 24px 156px;
    display: flex;
    flex-direction: column;
    gap: 16px;
    overflow-y: auto;
    position: relative;
  }
  .feed-title-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
  }
  .feed-title {
    font-size: 15px;
    font-weight: 650;
    color: var(--color-text-secondary);
  }
  .feed-link {
    border: 0;
    background: transparent;
    color: var(--color-accent-text);
    font-size: 12px;
    font-weight: 650;
    cursor: pointer;
    padding: 0;
  }

  /* Empty State: Pure Floating Beam Mascot (NO squircle border) */
  .empty-box {
    margin: auto;
    text-align: center;
    max-width: 240px;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 7px;
  }
  .mascot-bare {
    width: 164px;
    height: 164px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    margin-bottom: 4px;
    will-change: transform;
    animation: floatMascot 2.8s ease-in-out infinite;
  }
  :global([data-reduced='true']) .mascot-bare,
  :global(.still-app) .mascot-bare,
  :global(.hidden-app) .mascot-bare {
    animation: none;
  }
  @keyframes floatMascot {
    0%, 100% { transform: translateY(0) scale(1); }
    50% { transform: translateY(-7px) scale(1.015); }
  }
  .empty-box h3 {
    font-size: 16px;
    font-weight: 750;
    margin: 0;
  }
  .empty-box p {
    font-size: 12.5px;
    color: var(--color-text-secondary);
    line-height: 1.4;
    margin: 0;
  }

  /* Floating Multi-Send Strip (CLS = 0: overlay so Transfers/Mascot never jump) */
  .multi-inline {
    position: absolute;
    top: 14px;
    left: 24px;
    right: 24px;
    z-index: 8;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 8px 8px 8px 18px;
    border-radius: 999px;
    background: var(--color-surface-raised);
    box-shadow: 0 12px 28px rgba(0, 0, 0, 0.42);
  }
  .multi-inline span {
    font-size: 12.5px;
    font-weight: 650;
    color: var(--color-text-primary);
  }
  .multi-inline button {
    border: 0;
    background: var(--color-accent);
    color: #fff;
    font-size: 12px;
    font-weight: 700;
    padding: 6px 15px;
    border-radius: 999px;
    cursor: pointer;
  }

  /* Borderless Staging Section with Swipeable + Tap-to-Preview Cards */
  .staging-section {
    background: var(--color-surface);
    border-radius: 18px;
    padding: 13px;
    box-shadow: var(--elevation-1);
  }
  .staging-top {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 10px;
  }
  .staging-top strong {
    font-size: 13px;
    display: inline-flex;
    align-items: center;
    gap: 7px;
  }
  .staging-top .pill {
    font-size: 10.5px;
    padding: 2px 8px;
    border-radius: 999px;
    background: var(--color-accent-subtle);
    color: var(--color-accent-text);
    font-weight: 700;
  }
  .staged-text-box {
    padding: 10px 12px;
    border-radius: 12px;
    background: var(--color-surface-sunken);
    font-size: 13px;
    color: var(--color-text-primary);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .preview-strip {
    display: flex;
    gap: 10px;
    overflow-x: auto;
    padding-bottom: 4px;
    scroll-snap-type: x proximity;
    scrollbar-width: none;
  }
  .preview-strip::-webkit-scrollbar {
    display: none;
  }
  .preview-card {
    position: relative;
    width: 112px;
    flex-shrink: 0;
    scroll-snap-align: start;
    background: var(--color-surface-sunken);
    border-radius: 13px;
    overflow: hidden;
    display: flex;
    flex-direction: column;
    transition: transform 150ms ease;
  }
  .preview-open {
    width: 100%;
    padding: 0;
    border: 0;
    background: transparent;
    color: inherit;
    text-align: left;
    font: inherit;
    display: flex;
    flex-direction: column;
    cursor: pointer;
  }
  .preview-card:hover {
    transform: translateY(-2px);
  }
  .preview-visual {
    height: 74px;
    width: 100%;
    position: relative;
    overflow: hidden;
    display: grid;
    place-items: center;
    background: #162238;
    color: var(--color-accent-text);
  }
  .preview-visual img {
    width: 100%;
    height: 100%;
    object-fit: cover;
    display: block;
  }
  .play-badge {
    position: absolute;
    width: 26px;
    height: 26px;
    border-radius: 50%;
    background: rgba(10, 12, 18, 0.76);
    color: #fff;
    display: grid;
    place-items: center;
  }
  .preview-rm {
    position: absolute;
    top: 4px;
    right: 4px;
    width: 24px;
    height: 24px;
    border-radius: 50%;
    border: 0;
    background: rgba(10, 12, 18, 0.74);
    color: #fff;
    font-size: 11px;
    font-weight: 700;
    cursor: pointer;
    display: grid;
    place-items: center;
    padding: 0;
  }
  .preview-badge {
    position: absolute;
    left: 6px;
    bottom: 5px;
    font-size: 9px;
    font-weight: 800;
    padding: 2px 5px;
    border-radius: 5px;
    background: rgba(10, 12, 18, 0.76);
    color: #fff;
  }
  .preview-info {
    padding: 6px 8px;
  }
  .preview-name {
    font-size: 11px;
    font-weight: 650;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .preview-size {
    font-size: 10px;
    color: var(--color-text-secondary);
    margin-top: 1px;
  }
  .staging-foot {
    margin-top: 9px;
    display: flex;
    align-items: center;
    justify-content: space-between;
    font-size: 11.5px;
    color: var(--color-text-secondary);
  }
  .tx-list {
    display: flex;
    flex-direction: column;
    gap: 10px;
  }

  /* Tap-to-Preview Lightbox */
  .file-lightbox {
    position: absolute;
    inset: 0;
    z-index: 30;
    background: rgba(7, 9, 15, 0.9);
    backdrop-filter: blur(14px);
    display: flex;
    flex-direction: column;
    padding: 16px;
    gap: 12px;
  }
  .lb-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    color: #fff;
  }
  .lb-head strong {
    font-size: 14px;
    font-weight: 700;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .lb-close {
    border: 0;
    width: 32px;
    height: 32px;
    border-radius: 50%;
    background: rgba(255, 255, 255, 0.14);
    color: #fff;
    font-size: 16px;
    cursor: pointer;
  }
  .lb-body {
    flex: 1;
    display: grid;
    place-items: center;
    overflow: hidden;
    border-radius: 16px;
    background: rgba(255, 255, 255, 0.04);
  }
  .lb-body img {
    max-width: 100%;
    max-height: 100%;
    object-fit: contain;
    border-radius: 12px;
  }
  .lb-fallback {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 8px;
    color: #fff;
    font-weight: 700;
  }
  .lb-meta {
    font-size: 12px;
    color: rgba(255, 255, 255, 0.72);
    text-align: center;
  }
</style>
