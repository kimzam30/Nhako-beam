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

  // Drag-to-rearrange with origin re-anchoring & FLIP sibling glide (all devices always remain visible),
  // plus touch long-press to open the device sheet (matching DeviceOrb.svelte).
  function onBubblePointerDown(e: PointerEvent, d: Device) {
    if (e.button !== 0 && e.pointerType !== 'touch') return;
    const btn = e.currentTarget as HTMLElement;
    const startX = e.clientX;
    const startY = e.clientY;
    let originX = startX;
    let originY = startY;
    let moved = false;
    let longPressed = false;
    let lastSwapAt = 0;
    let done = false;
    const canDrag = orderedDevices.length >= 2;
    const holdTimer =
      e.pointerType === 'touch'
        ? setTimeout(() => {
            if (done || moved) return;
            longPressed = true;
            app.sheet = { kind: 'device', deviceId: d.id };
          }, 520)
        : null;
    try {
      btn.setPointerCapture(e.pointerId);
    } catch {
      // Ignore if pointer capture is unsupported.
    }

    const onMove = (ev: PointerEvent) => {
      if (done || longPressed) return;
      if (!moved && Math.hypot(ev.clientX - startX, ev.clientY - startY) > 9) {
        if (holdTimer) clearTimeout(holdTimer);
        if (!canDrag) return;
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
      if (holdTimer) clearTimeout(holdTimer);
      btn.removeEventListener('pointermove', onMove);
      btn.removeEventListener('pointerup', finish);
      btn.removeEventListener('pointercancel', finish);
      btn.removeEventListener('lostpointercapture', finish);
      if (moved || longPressed) {
        if (moved) {
          draggingId = null;
          dragTransform = '';
          triggerJiggle(d.id);
        }
        // Suppress the trailing click after a drag or long-press so it never accidentally opens the file picker.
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
</script>

<div class="stage" class:compact data-testid="radar" data-stage="simple">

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
          {@const isSnapped = app.drag?.snappedId === d.id}
          {@const isNear = app.drag?.nearId === d.id}
          {@const isDropOver = isSnapped || isNear}
          {@const activeTr = app.visibleTransfers.find(
            (tr) =>
              tr.deviceId === d.id &&
              (tr.status === 'waiting' || tr.status === 'connecting' || tr.status === 'transferring' || tr.status === 'reconnecting' || tr.status === 'paused'),
          )}
          {@const orbState = isSnapped
            ? 'snapped'
            : isNear
              ? 'target'
              : activeTr?.status === 'waiting'
                ? 'waiting'
                : activeTr
                  ? 'busy'
                  : !canSend
                    ? 'offline'
                    : 'idle'}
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
            data-state={orbState}
            data-trusted={d.trusted ? 'true' : undefined}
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
    /* Pure CSS atmospheric liquid-light backdrop: zero JS timers, zero canvas repaints, 0% idle CPU */
    background:
      radial-gradient(62% 58% at 28% 34%, rgba(10, 132, 255, 0.085) 0%, transparent 100%),
      radial-gradient(58% 54% at 74% 58%, rgba(120, 145, 255, 0.075) 0%, transparent 100%),
      radial-gradient(52% 48% at 48% 68%, rgba(90, 200, 250, 0.065) 0%, transparent 100%),
      var(--color-canvas);
  }
  :global([data-theme='dark']) .stage {
    background:
      radial-gradient(64% 60% at 26% 32%, rgba(30, 110, 235, 0.14) 0%, transparent 100%),
      radial-gradient(58% 54% at 76% 56%, rgba(72, 96, 196, 0.11) 0%, transparent 100%),
      radial-gradient(50% 46% at 46% 70%, rgba(42, 152, 210, 0.08) 0%, transparent 100%),
      var(--color-canvas);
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
  /* True Apple Liquid Glass medallion with crisp border rim (zero backdrop-filter or mask-composite churn) */
  .orb {
    position: relative;
    width: var(--orb-size, 90px);
    height: var(--orb-size, 90px);
    border-radius: 50%;
    border: 1px solid rgba(15, 23, 42, 0.09);
    display: grid;
    place-items: center;
    background:
      radial-gradient(circle at 32% 24%, rgba(255, 255, 255, 0.72) 0%, rgba(255, 255, 255, 0) 54%),
      linear-gradient(148deg, rgba(255, 255, 255, 0.90) 0%, rgba(242, 245, 251, 0.80) 100%);
    box-shadow:
      0 14px 28px -12px rgba(0, 0, 0, 0.20),
      0 3px 10px -2px rgba(0, 0, 0, 0.10),
      inset 0 1px 1px rgba(255, 255, 255, 0.80),
      inset 0 -1px 0.5px rgba(0, 0, 0, 0.06);
    color: var(--color-text-primary);
    transition: background-color var(--duration-fast) ease, box-shadow 0.24s ease, transform 0.24s cubic-bezier(0.22, 1, 0.36, 1);
  }
  .bubble-item:hover:not(.dragging):not(.offline) .orb {
    animation: jellySettle 0.52s cubic-bezier(0.22, 1, 0.36, 1);
  }
  .bubble-item.dragging .orb {
    will-change: transform;
  }
  :global([data-theme='dark']) .orb {
    border-color: rgba(255, 255, 255, 0.14);
    background:
      radial-gradient(circle at 32% 24%, rgba(255, 255, 255, 0.16) 0%, rgba(255, 255, 255, 0) 56%),
      linear-gradient(148deg, rgba(255, 255, 255, 0.11) 0%, rgba(255, 255, 255, 0.05) 100%);
    box-shadow:
      0 16px 32px -12px rgba(0, 0, 0, 0.68),
      0 4px 12px -2px rgba(0, 0, 0, 0.42),
      inset 0 1px 0.5px rgba(255, 255, 255, 0.26),
      inset 0 -1px 0.5px rgba(255, 255, 255, 0.05);
  }
  .bubble-item.selected .orb,
  .bubble-item.drop-over .orb {
    border-color: var(--color-accent);
    background: color-mix(in srgb, var(--color-accent) 18%, var(--color-surface));
    box-shadow:
      0 0 0 2px var(--color-accent),
      0 16px 34px -10px color-mix(in srgb, var(--color-accent) 32%, transparent),
      inset 0 1px 1px rgba(255, 255, 255, 0.32);
  }
  .orb.jiggle {
    animation: jellySettle 0.56s cubic-bezier(0.22, 1, 0.36, 1);
  }
  @keyframes jellySettle {
    0%   { transform: scale(1, 1); }
    20%  { transform: scale(1.08, 0.93); }
    45%  { transform: scale(0.96, 1.05); }
    70%  { transform: scale(1.02, 0.99); }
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
