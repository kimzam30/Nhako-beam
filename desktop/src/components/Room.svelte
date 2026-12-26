<script lang="ts">
  // Adaptive high-detail Lofi Room (6 themes × Landscape 16:9 & Portrait 9:16 WebP) with
  // grid-measured borderless room-item hotspots, compact device pills, and Multi-Send Select mode.
  import { app } from '../lib/state/app.svelte';
  import { prefs } from '../lib/state/prefs.svelte';
  import { t } from '../lib/copy';
  import { mascotMood, nextChange } from '../lib/stage/mood';
  import { roomThemeById, type RoomItemAnchor } from '../lib/stage/roomThemes';
  import type { Device } from '../lib/engine/types';
  import type { RoomLayout } from '../lib/stage/room';
  import Icon from './Icon.svelte';

  interface Props {
    width: number;
    height: number;
    layout: RoomLayout;
    selectedIds?: string[];
    selecting?: boolean;
    onpick: (deviceId: string) => void;
  }

  let { width, height, layout, selectedIds = $bindable([]), selecting = $bindable(false), onpick }: Props = $props();

  const MAX_DEVICES = 8;
  const kindIcon: Record<Device['kind'], string> = {
    laptop: 'laptop',
    desktop: 'desktop-tower',
    phone: 'device-mobile',
    tablet: 'device-tablet',
  };

  const isPortrait = $derived(height > width);
  const theme = $derived(roomThemeById(prefs.roomPerson));
  const bgSrc = $derived(isPortrait ? theme.port : theme.land);
  const anchors = $derived(isPortrait ? theme.itemsPort : theme.itemsLand);

  // Pair online-first room devices to the room's measured item anchors (upper/middle safe zones first).
  const orderedDevices = $derived.by(() => {
    const all = [...layout.room.map((r) => r.device), ...layout.rest];
    return all.sort((a, b) => {
      const aLive = a.reachable || a.wakeable ? 1 : 0;
      const bLive = b.reachable || b.wakeable ? 1 : 0;
      if (aLive !== bLive) return bLive - aLive;
      return a.name.localeCompare(b.name);
    });
  });

  let assignMode = $state(false);

  // Resolve anchor -> device map: honor persisted per-room bindings first, then auto-fill remaining devices.
  const anchorDeviceMap = $derived.by(() => {
    const explicit = prefs.roomBindings[theme.id] ?? {};
    const byId = new Map(orderedDevices.map((d) => [d.id, d]));
    const result = new Map<string, Device>();
    const used = new Set<string>();
    for (const anchor of anchors) {
      const boundId = explicit[anchor.id];
      const dev = boundId ? byId.get(boundId) : undefined;
      if (dev && !used.has(dev.id)) {
        result.set(anchor.id, dev);
        used.add(dev.id);
      }
    }
    const unbound = orderedDevices.filter((d) => !used.has(d.id));
    let idx = 0;
    for (const anchor of anchors) {
      if (idx >= unbound.length) break;
      if (!result.has(anchor.id)) {
        result.set(anchor.id, unbound[idx++]!);
      }
    }
    return result;
  });

  const placements = $derived.by(() => {
    const out: { device: Device | null; anchor: RoomItemAnchor }[] = [];
    for (const anchor of anchors) {
      const device = anchorDeviceMap.get(anchor.id) ?? null;
      if (!assignMode && !device) continue;
      out.push({ device, anchor });
    }
    return out;
  });

  function toggleAssignMode() {
    assignMode = !assignMode;
    if (assignMode && selecting) {
      selecting = false;
      selectedIds = [];
    }
  }

  function handleAnchorAssign(anchor: RoomItemAnchor, current: Device | null) {
    if (!orderedDevices.length) return;
    const curIdx = current ? orderedDevices.findIndex((d) => d.id === current.id) : -1;
    let next: Device | null = null;
    if (curIdx < 0) {
      const assignedIds = new Set(Array.from(anchorDeviceMap.values()).map((d) => d.id));
      next = orderedDevices.find((d) => !assignedIds.has(d.id)) ?? orderedDevices[0] ?? null;
    } else if (curIdx + 1 < orderedDevices.length) {
      next = orderedDevices[curIdx + 1] ?? null;
    } else {
      next = null;
    }
    prefs.setRoomBinding(theme.id, anchor.id, next?.id ?? null);
  }

  const sendableCount = $derived(orderedDevices.filter((d) => d.reachable || d.wakeable).length);
  const selectedSet = $derived(new Set(selectedIds));

  // Keep multi-select clean if devices go offline.
  $effect(() => {
    if (selecting && sendableCount < 2) {
      selecting = false;
      selectedIds = [];
    }
  });

  function toggleSelectMode() {
    if (selecting) {
      selecting = false;
      selectedIds = [];
    } else {
      selecting = true;
    }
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

  function handleContext(e: MouseEvent, d: Device) {
    e.preventDefault();
    app.sheet = { kind: 'device', deviceId: d.id };
  }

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

  // Keep mascot mood semantics intact for screen readers & tests.
  const moving = $derived(app.activeTransfers.find((x) => x.status === 'transferring' || x.status === 'connecting' || x.status === 'reconnecting'));
  let now = $state(Date.now());
  const moodInput = $derived({
    now,
    started: app.engineReady,
    offline: app.discovery === 'offline',
    searching: app.discovery === 'searching',
    devices: placements.length,
    sending: moving?.direction === 'send',
    receiving: moving?.direction === 'receive',
    looking: !!app.drag?.nearId,
    moments: app.moments,
  });
  const mood = $derived(mascotMood(moodInput));
  $effect(() => {
    const at = nextChange(moodInput);
    if (at === null) return;
    const timer = setTimeout(() => (now = Date.now()), at - Date.now() + 20);
    return () => clearTimeout(timer);
  });
</script>

<div
  class="radar room"
  class:recede={!!app.sheet}
  data-testid="radar"
  data-stage="room"
  data-theme-room={theme.id}
  data-discovery={app.discovery}
  data-mood={mood}
  role="presentation"
>
  <img class="room-art" src={bgSrc} alt="" draggable="false" />
  <div class="room-vignette" aria-hidden="true"></div>

  <span class="sr-mascot" role="img" aria-label="{app.selfName || 'This device'}, {mood}" data-testid="mascot" data-state={mood}></span>

  <div class="room-select-bar">
    {#if selecting && selectedIds.length > 0 && !assignMode}
      <span class="sel-pill" data-testid="stage-selected-count">{t('stage.selectedCount', { n: selectedIds.length })}</span>
    {/if}
    <button class="select-btn" class:active={assignMode} aria-pressed={assignMode} onclick={toggleAssignMode} data-testid="room-assign-toggle">
      {assignMode ? 'Done' : 'Room Items'}
    </button>
    {#if sendableCount >= 2 && !assignMode}
      <button class="select-btn" class:active={selecting} aria-pressed={selecting} onclick={toggleSelectMode} data-testid="stage-select-toggle">
        {selecting ? t('stage.done') : t('stage.select')}
      </button>
    {/if}
  </div>

  {#if assignMode}
    <div class="assign-hint" role="status">Tap any room item to assign or clear a device</div>
  {/if}

  {#each placements as { device: d, anchor } (anchor.id)}
    {@const usable = !!d && (d.reachable || d.wakeable)}
    {@const isSelected = !assignMode && selecting && !!d && selectedSet.has(d.id)}
    {@const isSnapped = !!d && app.drag?.snappedId === d.id}
    {@const isDrop = isSnapped || (!!d && app.drag?.nearId === d.id)}
    {@const isWaiting = !!d && app.activeTransfers.some((tr) => tr.deviceId === d.id && tr.status === 'waiting')}
    {@const state = isSnapped ? 'snapped' : isWaiting ? 'waiting' : !usable ? 'offline' : 'idle'}
    {@const pillActive = isSelected || isDrop || (assignMode && !!d)}
    {@const cx = Math.min(92, Math.max(8, anchor.l + anchor.w / 2))}
    {@const cy = Math.min(84, Math.max(14, anchor.t + anchor.h / 2))}
    <button
      use:registerOrb={usable && d ? d.id : null}
      class="room-item"
      class:tag-top={anchor.tagTop}
      class:offline={!assignMode && !usable}
      class:selected={pillActive}
      class:assign-empty={assignMode && !d}
      style:left="{cx}%"
      style:top="{cy}%"
      data-testid={d ? `orb-${d.id}` : `room-item-${anchor.id}`}
      data-state={d ? state : undefined}
      data-trusted={d?.trusted ? 'true' : undefined}
      aria-disabled={!assignMode && !usable}
      aria-label={d ? `${d.name}, ${anchor.label}` : `Assign device to ${anchor.label}`}
      aria-pressed={selecting && !assignMode ? isSelected : undefined}
      title={d ? `${d.name} · ${anchor.label}` : `Assign ${anchor.label}`}
      onclick={() => (assignMode ? handleAnchorAssign(anchor, d) : d && handleDeviceClick(d))}
      oncontextmenu={(e) => d && handleContext(e, d)}
    >
      <span class="anchor-cue" aria-hidden="true"><span class="anchor-dot"></span></span>
      <span class="item-tag">
        {#if selecting && !assignMode}
          <span class="item-check" class:on={isSelected} aria-hidden="true">
            {#if isSelected}<Icon name="check" size={10} weight="bold" />{/if}
          </span>
        {/if}
        <Icon name={d ? kindIcon[d.kind] : 'sparkle'} size={13} />
        <span class="item-name">
          {#if assignMode && d}
            {d.name} · {anchor.label}
          {:else if assignMode}
            + {anchor.label}
          {:else if d}
            {d.name}
          {/if}
        </span>
      </span>
    </button>
  {/each}
</div>

<style>
  .room {
    position: absolute;
    inset: 0;
    overflow: hidden;
    background: #0a0c12;
    user-select: none;
    -webkit-user-select: none;
  }
  .room.recede .room-art {
    filter: brightness(0.55) blur(2px);
    transform: scale(1.02);
  }
  .room-art {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    object-fit: cover;
    display: block;
    transition: filter 240ms ease, transform 320ms ease;
    pointer-events: none;
  }
  .room-vignette {
    position: absolute;
    inset: 0;
    pointer-events: none;
    background: linear-gradient(180deg, rgba(8, 10, 16, 0.48) 0%, rgba(8, 10, 16, 0) 20%, rgba(8, 10, 16, 0) 64%, rgba(8, 10, 16, 0.80) 100%);
  }
  .sr-mascot {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip: rect(0, 0, 0, 0);
  }
  .room-select-bar {
    position: absolute;
    top: 72px;
    right: 18px;
    z-index: 12;
    display: flex;
    align-items: center;
    gap: 8px;
  }
  .assign-hint {
    position: absolute;
    top: 112px;
    left: 50%;
    transform: translateX(-50%);
    z-index: 12;
    padding: 6px 14px;
    border-radius: 999px;
    background: rgba(10, 13, 22, 0.90);
    color: #ffd447;
    font-size: 12px;
    font-weight: 650;
    white-space: nowrap;
    pointer-events: none;
  }
  .sel-pill {
    padding: 5px 12px;
    border-radius: 999px;
    background: rgba(12, 15, 24, 0.88);
    color: #fff;
    font-size: 12px;
    font-weight: 650;
  }
  .select-btn {
    border: 0;
    padding: 6px 13px;
    border-radius: 999px;
    background: rgba(12, 15, 24, 0.86);
    color: #fff;
    font-size: 12px;
    font-weight: 700;
    cursor: pointer;
    box-shadow: 0 6px 16px rgba(0, 0, 0, 0.30);
    transition: background-color 150ms ease, color 150ms ease;
  }
  .select-btn.active {
    background: #ffd447;
    color: #151209;
  }

  /* Unified >= 48px clickable Lofi nodes: always-visible glowing anchor ring + attached pill in ONE target */
  .room-item {
    position: absolute;
    z-index: 8;
    transform: translate(-50%, -50%);
    min-width: 56px;
    min-height: 56px;
    padding: 6px;
    border: 0;
    border-radius: 18px;
    background: transparent;
    display: inline-flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 5px;
    cursor: pointer;
    transition: transform 180ms cubic-bezier(0.22, 1, 0.36, 1), opacity 160ms ease;
  }
  .room-item.tag-top {
    flex-direction: column-reverse;
  }
  .room-item.offline {
    opacity: 0.48;
    cursor: default;
  }
  .room-item:hover:not(.offline) {
    transform: translate(-50%, -50%) scale(1.05);
  }
  .anchor-cue {
    width: 22px;
    height: 22px;
    border-radius: 50%;
    background: rgba(77, 160, 255, 0.24);
    border: 1.5px solid rgba(77, 160, 255, 0.88);
    box-shadow: 0 0 14px rgba(77, 160, 255, 0.45);
    display: inline-grid;
    place-items: center;
    transition: background-color 160ms ease, border-color 160ms ease, box-shadow 160ms ease;
  }
  .anchor-dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
    background: #fff;
  }
  .room-item.selected .anchor-cue,
  .room-item:hover:not(.offline) .anchor-cue {
    background: rgba(255, 212, 71, 0.34);
    border-color: #ffd447;
    box-shadow: 0 0 18px rgba(255, 212, 71, 0.65);
  }
  .room-item.selected .anchor-dot {
    background: #ffd447;
  }
  .room-item.assign-empty .anchor-cue {
    background: rgba(124, 192, 255, 0.28);
    border-color: rgba(124, 192, 255, 0.85);
  }
  .item-tag {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    padding: 4px 10px 4px 8px;
    border-radius: 999px;
    background: rgba(10, 13, 22, 0.90);
    border: 1px solid rgba(255, 255, 255, 0.16);
    color: #fff;
    font-size: 12px;
    font-weight: 700;
    white-space: nowrap;
    box-shadow: 0 4px 14px rgba(0, 0, 0, 0.5);
    transition: background-color 160ms ease, color 160ms ease, border-color 160ms ease;
  }
  .room-item:hover:not(.offline) .item-tag,
  .room-item.selected .item-tag {
    background: #ffd447;
    border-color: #ffd447;
    color: #151209;
  }
  .item-name {
    max-width: 190px;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .item-check {
    width: 14px;
    height: 14px;
    border-radius: 50%;
    border: 1.5px solid rgba(255, 255, 255, 0.55);
    display: inline-flex;
    align-items: center;
    justify-content: center;
  }
  .item-check.on {
    background: #151209;
    border-color: #151209;
    color: #ffd447;
  }
</style>
