<script lang="ts">
  // Apple Liquid Glass adaptive-bubble Home stage:
  // quiet atmospheric liquid-light backdrop, frosted directional-rim glass medallions,
  // adaptive density sizing, subtle organic droplet jiggle, and drag-to-rearrange.
  import { app } from '../lib/state/app.svelte';
  import { MAX_DEVICES } from '../lib/state/groups';
  import { prefs } from '../lib/state/prefs.svelte';
  import { t } from '../lib/copy';
  import type { Device } from '../lib/engine/types';
  import { springIn, quickOut } from '../lib/motion/transitions';
  import Icon from './Icon.svelte';
  import PixelBolt from './PixelBolt.svelte';

  interface Props {
    selectedIds: string[];
    selecting: boolean;
    onpick: (deviceId: string) => void;
  }

  let { selectedIds = $bindable([]), selecting = $bindable(false), onpick }: Props = $props();

  const kindIcon: Record<Device['kind'], string> = {
    phone: 'device-mobile',
    tablet: 'device-tablet',
    desktop: 'desktop-tower',
    laptop: 'laptop',
  };

  let meshCanvas: HTMLCanvasElement | undefined = $state();
  let fieldEl: HTMLDivElement | undefined = $state();
  let jiggleMap = $state<Record<string, number>>({});
  let draggingId = $state<string | null>(null);
  let dragTransform = $state('');

  const compact = $derived(app.layout === 'compact');
  const selectedSet = $derived(new Set(selectedIds));

  // Merge user's persisted custom bubble order with live radarDevices so every device is always visible.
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

  // Adaptive sizing: fewer devices => generous Apple-style medallions, more => refined compact discs.
  const metrics = $derived.by(() => {
    const n = orderedDevices.length;
    if (n <= 2) {
      return compact
        ? { orb: 108, itemW: 136, icon: 38, name: 14, gap: '28px 24px' }
        : { orb: 120, itemW: 150, icon: 42, name: 14, gap: '32px 38px' };
    }
    if (n <= 4) {
      return compact
        ? { orb: 90, itemW: 114, icon: 32, name: 13.5, gap: '24px 20px' }
        : { orb: 104, itemW: 130, icon: 36, name: 13.5, gap: '28px 30px' };
    }
    if (n <= 7) {
      return compact
        ? { orb: 74, itemW: 96, icon: 27, name: 12.5, gap: '18px 14px' }
        : { orb: 86, itemW: 110, icon: 30, name: 12.5, gap: '22px 22px' };
    }
    return compact
      ? { orb: 62, itemW: 80, icon: 23, name: 11.5, gap: '14px 10px' }
      : { orb: 74, itemW: 94, icon: 26, name: 12, gap: '18px 16px' };
  });

  // Prune selected ids that disappeared or went completely offline.
  $effect(() => {
    if (!selectedIds.length) return;
    const valid = selectedIds.filter((id) => {
      const d = app.device(id);
      return !!d && (d.reachable || d.wakeable);
    });
    if (valid.length !== selectedIds.length) selectedIds = valid;
  });

  // Exit select mode automatically if fewer than 2 devices remain sendable.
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

  function triggerJiggle(id: string) {
    jiggleMap = { ...jiggleMap, [id]: (jiggleMap[id] ?? 0) + 1 };
    setTimeout(() => {
      const next = { ...jiggleMap };
      delete next[id];
      jiggleMap = next;
    }, 620);
  }

  function handleOrbClick(d: Device) {
    if (!d.reachable && !d.wakeable) return;
    triggerJiggle(d.id);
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

  function handleOrbMenu(e: MouseEvent, d: Device) {
    e.preventDefault();
    app.sheet = { kind: 'device', deviceId: d.id };
  }

  function routeTone(d: Device): 'lan' | 'relay' | 'wake' | 'off' {
    if (d.reachable) return d.route === 'nearby' ? 'lan' : 'relay';
    if (d.wakeable) return 'wake';
    return 'off';
  }

  function routeText(d: Device): string {
    if (!d.reachable && !d.wakeable) return t('home.orb.offline');
    if (!d.reachable) return t('home.orb.asleep');
    return d.route === 'nearby' ? t('transfer.route.nearby') : t('stage.circle');
  }

  function statusLabel(d: Device): string {
    if (!d.reachable && !d.wakeable) return t('home.orb.offline');
    if (!d.reachable) return t('home.orb.asleep');
    return t('devices.ready');
  }

  // Drag-to-rearrange with origin re-anchoring & FLIP sibling glide (all devices always remain visible).
  function onBubblePointerDown(e: PointerEvent, d: Device) {
    if (e.button !== 0 || orderedDevices.length < 2) return;
    const btn = e.currentTarget as HTMLElement;
    const startX = e.clientX;
    const startY = e.clientY;
    let originX = startX;
    let originY = startY;
    let moved = false;
    let lastSwapAt = 0;
    let done = false;
    try {
      btn.setPointerCapture(e.pointerId);
    } catch {
      // Ignore if pointer capture is unsupported.
    }

    const onMove = (ev: PointerEvent) => {
      if (done) return;
      if (!moved && Math.hypot(ev.clientX - startX, ev.clientY - startY) > 9) {
        moved = true;
        draggingId = d.id;
      }
      if (!moved) return;

      const dx = ev.clientX - originX;
      const dy = ev.clientY - originY;
      const tilt = Math.max(-0.06, Math.min(0.06, dx * 0.00045));
      const sx = (1.06 + Math.abs(tilt)).toFixed(3);
      const sy = (1.06 - Math.abs(tilt) * 0.65).toFixed(3);
      dragTransform = `translate3d(${dx}px, ${dy}px, 0) scale(${sx}, ${sy})`;

      const now = performance.now();
      if (now - lastSwapAt < 160 || !fieldEl) return;

      const siblings = [...fieldEl.querySelectorAll<HTMLElement>('[data-bubble-id]')].filter((el) => el.dataset.bubbleId !== d.id);
      for (const sib of siblings) {
        const r = sib.getBoundingClientRect();
        const dist = Math.hypot(ev.clientX - (r.left + r.width / 2), ev.clientY - (r.top + r.height / 2));
        if (dist < metrics.orb * 0.58) {
          const targetId = sib.dataset.bubbleId;
          if (!targetId) break;
          const currentIds = orderedDevices.map((x) => x.id);
          const fromIdx = currentIds.indexOf(d.id);
          const toIdx = currentIds.indexOf(targetId);
          if (fromIdx >= 0 && toIdx >= 0 && fromIdx !== toIdx) {
            const myBefore = btn.getBoundingClientRect();
            const nextOrder = [...currentIds];
            nextOrder.splice(fromIdx, 1);
            nextOrder.splice(toIdx, 0, d.id);
            prefs.bubbleOrder = nextOrder;
            prefs.save();
            lastSwapAt = now;
            triggerJiggle(targetId);

            // Re-anchor origin after Svelte commits the new DOM slot so the dragged bubble never jumps.
            queueMicrotask(() => {
              if (done || !btn.isConnected) return;
              const myAfter = btn.getBoundingClientRect();
              originX += myAfter.left - myBefore.left;
              originY += myAfter.top - myBefore.top;
              const ndx = ev.clientX - originX;
              const ndy = ev.clientY - originY;
              dragTransform = `translate3d(${ndx}px, ${ndy}px, 0) scale(${sx}, ${sy})`;
            });
          }
          break;
        }
      }
    };

    const finish = () => {
      if (done) return;
      done = true;
      btn.removeEventListener('pointermove', onMove);
      btn.removeEventListener('pointerup', finish);
      btn.removeEventListener('pointercancel', finish);
      btn.removeEventListener('lostpointercapture', finish);
      if (moved) {
        draggingId = null;
        dragTransform = '';
        triggerJiggle(d.id);
        // Suppress the trailing click after a drag so rearranging never accidentally opens the file picker.
        const eat = (ev: Event) => {
          ev.stopPropagation();
          ev.preventDefault();
        };
        addEventListener('click', eat, { capture: true, once: true });
        setTimeout(() => removeEventListener('click', eat, { capture: true }), 300);
      }
    };

    btn.addEventListener('pointermove', onMove);
    btn.addEventListener('pointerup', finish);
    btn.addEventListener('pointercancel', finish);
    btn.addEventListener('lostpointercapture', finish);
  }

  /** Registers an orb element as a magnetic drag-and-drop target. */
  function registerOrb(el: HTMLElement, id: string | null) {
    let current = id;
    if (current) app.orbEls.set(current, el);
    return {
      update(next: string | null) {
        if (current && app.orbEls.get(current) === el) app.orbEls.delete(current);
        current = next;
        if (current) app.orbEls.set(current, el);
      },
      destroy() {
        if (current && app.orbEls.get(current) === el) app.orbEls.delete(current);
      },
    };
  }

  // Subtle atmospheric liquid-light backdrop on a tiny 240x160 GPU-upscaled canvas (~12fps).
  // Re-triggers automatically when app.still, prefs.reducedMotion, or prefs.dark changes.
  $effect(() => {
    const canvas = meshCanvas;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const reduced = prefs.reducedMotion;
    const still = app.still;
    const isDark = prefs.dark;

    // A soft ambient radial mist looks identical at 240x160 upscaled by the GPU while cutting pixel fill by ~30x.
    const w = 240;
    const h = 160;
    if (canvas.width !== w || canvas.height !== h) {
      canvas.width = w;
      canvas.height = h;
    }

    let raf = 0;
    let lastDraw = 0;
    const FRAME_MS = 80; // ~12.5fps is silky for slow atmospheric light drift and keeps WebKitGTK < 1% CPU

    const draw = (now: number) => {
      const paused = reduced || still || document.hidden;
      if (!paused && lastDraw > 0 && now - lastDraw < FRAME_MS) {
        raf = requestAnimationFrame(draw);
        return;
      }
      lastDraw = now;
      const t = paused ? 0 : now * 0.00026;
      const lobes = isDark
        ? [
            { r: 0.64, cx: 0.26, cy: 0.32, dx: 0.16, dy: 0.12, sx: 1.0, sy: 0.8, col: 'rgba(30, 110, 235, 0.13)' },
            { r: 0.58, cx: 0.76, cy: 0.56, dx: 0.15, dy: 0.14, sx: -0.75, sy: 1.05, col: 'rgba(72, 96, 196, 0.11)' },
            { r: 0.50, cx: 0.46, cy: 0.70, dx: 0.17, dy: 0.10, sx: 0.55, sy: -0.85, col: 'rgba(42, 152, 210, 0.08)' },
          ]
        : [
            { r: 0.62, cx: 0.28, cy: 0.34, dx: 0.16, dy: 0.12, sx: 1.0, sy: 0.8, col: 'rgba(10, 132, 255, 0.085)' },
            { r: 0.58, cx: 0.74, cy: 0.58, dx: 0.14, dy: 0.15, sx: -0.7, sy: 1.1, col: 'rgba(120, 145, 255, 0.075)' },
            { r: 0.52, cx: 0.48, cy: 0.68, dx: 0.18, dy: 0.10, sx: 0.6, sy: -0.9, col: 'rgba(90, 200, 250, 0.065)' },
          ];

      ctx.clearRect(0, 0, w, h);
      const dim = Math.max(w, h);
      for (let i = 0; i < lobes.length; i++) {
        const l = lobes[i]!;
        const x = w * (l.cx + Math.sin(t * l.sx + i * 2.1) * l.dx);
        const y = h * (l.cy + Math.cos(t * l.sy + i * 1.7) * l.dy);
        const rad = dim * l.r * (1 + 0.08 * Math.sin(t * 1.2 + i));
        const g = ctx.createRadialGradient(x, y, 0, x, y, rad);
        g.addColorStop(0, l.col);
        g.addColorStop(1, 'rgba(0, 0, 0, 0)');
        ctx.fillStyle = g;
        ctx.fillRect(0, 0, w, h);
      }
      if (!paused) raf = requestAnimationFrame(draw);
    };

    const kick = () => {
      cancelAnimationFrame(raf);
      lastDraw = 0;
      raf = requestAnimationFrame(draw);
    };
    kick();
    const onVis = () => {
      if (!document.hidden) kick();
    };
    document.addEventListener('visibilitychange', onVis);
    return () => {
      cancelAnimationFrame(raf);
      document.removeEventListener('visibilitychange', onVis);
    };
  });
</script>

<div class="stage" class:compact data-testid="radar" data-stage="simple">
  <canvas class="ambient-mesh" bind:this={meshCanvas} aria-hidden="true"></canvas>

  {#if orderedDevices.length === 0}
    <div class="center-bolt" aria-hidden="true">
      <PixelBolt size={52} />
    </div>
  {:else}
    <div class="stage-inner">
      <div class="stage-bar">
        <div class="bar-left">
          {#if selecting && selectedIds.length > 0}
            <span class="sel-pill" in:springIn={{ scale: 0.85, y: 0, preset: 'snappy' }} out:quickOut={{ scale: 0.85, y: 0 }} data-testid="stage-selected-count">
              {t('stage.selectedCount', { n: selectedIds.length })}
            </span>
          {/if}
        </div>
        {#if sendableCount >= 2}
          <button class="select-action" class:active={selecting} aria-pressed={selecting} onclick={toggleSelectMode} data-testid="stage-select-toggle">
            {selecting ? t('stage.done') : t('stage.select')}
          </button>
        {/if}
      </div>

      <div class="bubble-field" bind:this={fieldEl} style:--cluster-gap={metrics.gap}>
        {#each orderedDevices as d, idx (d.id)}
          {@const canSend = d.reachable || d.wakeable}
          {@const isSelected = selecting && selectedSet.has(d.id)}
          {@const isDropOver = app.drag?.snappedId === d.id || app.drag?.nearId === d.id}
          {@const isDragging = draggingId === d.id}
          {@const isJiggling = (jiggleMap[d.id] ?? 0) > 0}
          <button
            use:registerOrb={canSend ? d.id : null}
            class="bubble-item"
            class:offline={!canSend}
            class:selected={isSelected}
            class:drop-over={isDropOver}
            class:dragging={isDragging}
            data-bubble-id={d.id}
            data-route={routeTone(d)}
            data-testid="orb-{d.id}"
            aria-disabled={!canSend}
            aria-label="{d.name}, {statusLabel(d)}"
            aria-pressed={selecting ? isSelected : undefined}
            style:--orb-size="{metrics.orb}px"
            style:--item-w="{metrics.itemW}px"
            style:--name-size="{metrics.name}px"
            style:transform={isDragging ? dragTransform : undefined}
            onpointerdown={(e) => onBubblePointerDown(e, d)}
            onclick={() => handleOrbClick(d)}
            oncontextmenu={(e) => handleOrbMenu(e, d)}
          >
            <span
              class="orb"
              class:jiggle={isJiggling}
              style:--jiggle-dur="{(6.2 + (idx % 4) * 1.1).toFixed(1)}s"
              style:--jiggle-delay="{(-idx * 1.3).toFixed(1)}s"
            >
              <Icon name={kindIcon[d.kind]} size={metrics.icon} />
              {#if isSelected}
                <span class="check-badge" aria-hidden="true">
                  <Icon name="check" size={11} weight="bold" />
                </span>
              {/if}
            </span>
            <span class="caption">
              <span class="name">{d.name}</span>
              <span class="sub">
                <span class="mini-dot" aria-hidden="true"></span>
                <span>{routeText(d)}</span>
              </span>
            </span>
          </button>
        {/each}
      </div>
    </div>
  {/if}
</div>

<style>
  .stage {
    position: absolute;
    inset: 0;
    display: flex;
    flex-direction: column;
    padding: 88px var(--space-5) calc(var(--panel-shown, 168px) + var(--space-3));
    overflow-y: auto;
    background: var(--color-canvas);
  }
  .ambient-mesh {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    pointer-events: none;
    z-index: 0;
  }
  .center-bolt {
    position: relative;
    z-index: 1;
    margin: auto;
    display: grid;
    place-items: center;
    opacity: 0.92;
  }
  .stage-inner {
    position: relative;
    z-index: 1;
    width: 100%;
    max-width: 720px;
    flex: 1;
    margin: 0 auto;
    display: flex;
    flex-direction: column;
  }
  .stage-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    min-height: 30px;
    padding: 0 var(--space-2);
  }
  .bar-left {
    display: flex;
    align-items: center;
    gap: var(--space-2);
  }
  .sel-pill {
    font-size: 12px;
    font-weight: 600;
    padding: 2px 10px;
    border-radius: var(--radius-full);
    background: color-mix(in srgb, var(--color-accent) 16%, transparent);
    color: var(--color-accent-text);
  }
  .select-action {
    border: 0;
    background: transparent;
    color: var(--color-accent-text);
    font-size: 13.5px;
    font-weight: 600;
    padding: 4px 8px;
    border-radius: var(--radius-sm);
    cursor: pointer;
    transition: opacity var(--duration-fast) ease;
  }
  .select-action:hover {
    opacity: 0.78;
  }
  .select-action:focus-visible {
    outline: 2px solid var(--color-focus-ring);
    outline-offset: 2px;
  }
  /* margin: auto 0 centers vertically when fitting without clipping top rows when scrolling */
  .bubble-field {
    flex: 0 0 auto;
    margin: auto 0;
    display: flex;
    flex-wrap: wrap;
    align-content: flex-start;
    justify-content: center;
    gap: var(--cluster-gap, 24px 20px);
    padding: 14px 4px 18px;
  }
  .bubble-item {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 10px;
    width: var(--item-w, 114px);
    padding: 4px;
    border: 0;
    background: transparent;
    color: var(--color-text-primary);
    cursor: grab;
    touch-action: none;
    position: relative;
    transition: transform 0.26s cubic-bezier(0.22, 1, 0.36, 1), opacity var(--duration-fast) ease;
  }
  .bubble-item:hover:not(.dragging):not(.offline) {
    transform: scale(1.04);
  }
  .bubble-item.dragging {
    cursor: grabbing;
    z-index: 30;
    transition: none;
  }
  .bubble-item.offline {
    opacity: 0.4;
    cursor: default;
  }
  .bubble-item:focus-visible {
    outline: 2px solid var(--color-focus-ring);
    outline-offset: 4px;
    border-radius: var(--radius-md);
  }
  /* True Apple Liquid Glass medallion with directional specular rim (GPU-only, zero CPU backdrop-filter) */
  .orb {
    position: relative;
    width: var(--orb-size, 90px);
    height: var(--orb-size, 90px);
    border-radius: 50%;
    display: grid;
    place-items: center;
    background:
      radial-gradient(circle at 32% 24%, rgba(255, 255, 255, 0.72) 0%, rgba(255, 255, 255, 0) 54%),
      linear-gradient(148deg, rgba(255, 255, 255, 0.88) 0%, rgba(242, 245, 251, 0.78) 100%);
    box-shadow:
      0 14px 28px -12px rgba(0, 0, 0, 0.22),
      0 3px 10px -2px rgba(0, 0, 0, 0.12),
      inset 0 1px 0.5px rgba(255, 255, 255, 0.55),
      inset 0 -1px 0.5px rgba(0, 0, 0, 0.08);
    color: var(--color-text-primary);
    animation: dropletAlive var(--jiggle-dur, 7.2s) ease-in-out var(--jiggle-delay, 0s) infinite;
    will-change: transform;
    transition: background-color var(--duration-fast) ease, box-shadow 0.24s ease;
  }
  :global([data-theme='dark']) .orb {
    background:
      radial-gradient(circle at 32% 24%, rgba(255, 255, 255, 0.16) 0%, rgba(255, 255, 255, 0) 56%),
      linear-gradient(148deg, rgba(255, 255, 255, 0.11) 0%, rgba(255, 255, 255, 0.05) 100%);
    box-shadow:
      0 16px 32px -12px rgba(0, 0, 0, 0.68),
      0 4px 12px -2px rgba(0, 0, 0, 0.42),
      inset 0 1px 0.5px rgba(255, 255, 255, 0.26),
      inset 0 -1px 0.5px rgba(255, 255, 255, 0.05);
  }
  .orb::before {
    content: '';
    position: absolute;
    inset: 0;
    border-radius: inherit;
    padding: 1px;
    background: linear-gradient(145deg, rgba(255, 255, 255, 0.34) 0%, rgba(255, 255, 255, 0.05) 45%, rgba(0, 0, 0, 0.08) 100%);
    -webkit-mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
    mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
    -webkit-mask-composite: xor;
    mask-composite: exclude;
    pointer-events: none;
  }
  .bubble-item.selected .orb,
  .bubble-item.drop-over .orb {
    background: color-mix(in srgb, var(--color-accent) 18%, var(--color-surface));
    box-shadow:
      0 0 0 2px var(--color-accent),
      0 16px 34px -10px color-mix(in srgb, var(--color-accent) 32%, transparent),
      inset 0 1px 1px rgba(255, 255, 255, 0.32);
  }
  .orb.jiggle {
    animation: jellySettle 0.56s cubic-bezier(0.22, 1, 0.36, 1);
  }
  @keyframes dropletAlive {
    0%, 100% {
      transform: translate3d(0, 0, 0) scale(1, 1);
    }
    25% {
      transform: translate3d(0, -1px, 0) scale(1.014, 0.988);
    }
    50% {
      transform: translate3d(0, 0.5px, 0) scale(0.99, 1.013);
    }
    75% {
      transform: translate3d(0, -0.5px, 0) scale(1.009, 0.993);
    }
  }
  @keyframes jellySettle {
    0%   { transform: scale(1, 1); }
    20%  { transform: scale(1.09, 0.92); }
    45%  { transform: scale(0.95, 1.06); }
    70%  { transform: scale(1.03, 0.98); }
    100% { transform: scale(1, 1); }
  }
  :global([data-reduced='true']) .orb,
  :global(.still-app) .orb {
    animation: none;
  }
  .check-badge {
    position: absolute;
    right: 1px;
    bottom: 1px;
    width: 22px;
    height: 22px;
    border-radius: 50%;
    display: grid;
    place-items: center;
    background: var(--color-accent);
    color: var(--color-on-accent);
    border: 2px solid var(--color-canvas);
  }
  .caption {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 2px;
    max-width: 100%;
  }
  .name {
    max-width: 100%;
    font-size: var(--name-size, 13px);
    font-weight: 560;
    letter-spacing: -0.015em;
    line-height: 1.2;
    text-align: center;
    color: var(--color-text-primary);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .sub {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    font-size: 11px;
    color: var(--color-text-secondary);
  }
  .mini-dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    flex: none;
    background: var(--color-text-disabled);
  }
  .bubble-item[data-route='lan'] .mini-dot {
    background: var(--color-success);
  }
  .bubble-item[data-route='relay'] .mini-dot {
    background: var(--color-accent);
  }
  .bubble-item[data-route='wake'] .mini-dot {
    background: var(--color-warning);
  }
</style>
