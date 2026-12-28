<script lang="ts">
  // The tray popover (desktop app only, 360 x 520): your devices, what's moving, requests waiting,
  // and "Open Nhako Beam". Click a device to pick files for it, or drop files on it. Files dropped
  // anywhere else go to the main window, which asks where to send them. "Send with Nhako Beam" in
  // the file manager opens it while the window is closed: the files wait at the top, and a click
  // on a device sends them. src-tauri/src/popover.rs.
  import { invoke } from '@tauri-apps/api/core';
  import { message } from './lib/engine/tauri';
  import { app } from './lib/state/app.svelte';
  import { prefs } from './lib/state/prefs.svelte';
  import { listenForTaps } from './lib/sounds.svelte';
  import { onFileDrop, onSendRequest } from './lib/shell';
  import { t } from './lib/copy';
  import { formatBytes, isLink, summarize } from './lib/format';
  import { springIn, quickOut, springFlip, stagger } from './lib/motion/transitions';
  import Button from './components/Button.svelte';
  import DeviceOrb from './components/DeviceOrb.svelte';
  import FileStack from './components/FileStack.svelte';
  import IconButton from './components/IconButton.svelte';
  import PixelBolt from './components/PixelBolt.svelte';
  import Icon from './components/Icon.svelte';
  import Toasts from './components/Toasts.svelte';
  import TransferCard from './components/TransferCard.svelte';
  import { homeStatus } from './lib/state/status';

  prefs.init();
  app.init({ popover: true });
  $effect(() => listenForTaps());

  $effect(() => {
    const root = document.documentElement;
    root.dataset.theme = prefs.dark ? 'dark' : 'light';
    root.dataset.motion = prefs.reducedMotion ? 'reduced' : 'full';
    root.dataset.reduced = String(prefs.reducedMotion);
    root.dataset.platform = 'desktop';
  });

  const devices = $derived(app.radarDevices.filter((d) => d.reachable || d.wakeable).slice(0, 8));
  const moving = $derived(app.activeTransfers.slice(0, 2));
  // The same line as Home's heading.
  const status = $derived(
    homeStatus({
      discovery: app.discovery,
      active: app.activeTransfers,
      reachable: app.reachable.length,
      staging: app.staged.length > 0 || app.stagedText !== null,
      deviceName: (id) => app.deviceName(id),
    }).text,
  );

  let dropOn = $state<string | null>(null);

  function deviceAt(x: number, y: number): string | null {
    const el = document.elementFromPoint(x, y)?.closest<HTMLElement>('[data-device]');
    return el?.dataset.device ?? null;
  }

  $effect(() => {
    if (!app.native) return;
    let off: (() => void) | undefined;
    let gone = false;
    void onFileDrop({
      enter: (x, y) => (dropOn = deviceAt(x, y)),
      over: (x, y) => (dropOn = deviceAt(x, y)),
      leave: () => (dropOn = null),
      drop: async (x, y, paths) => {
        const target = deviceAt(x, y);
        dropOn = null;
        if (!target) return void invoke('hand_to_main', { paths }).catch((e) => app.toast(message(e), 'danger'));
        const files = await app.stagePaths(paths);
        if (files.length) app.sendTo(target, files);
      },
    }).then((u) => (gone ? u() : (off = u)));
    return () => {
      gone = true;
      off?.();
    };
  });

  // Each time the tray opens it, the popover drops in from the tray on the snappy spring.
  let pop: HTMLElement | undefined = $state();
  let lastDrop = 0;
  function drop() {
    const now = performance.now();
    if (!pop || now - lastDrop < 600) return;
    lastDrop = now;
    const keys = prefs.reducedMotion
      ? [{ opacity: 0.4 }, { opacity: 1 }]
      : [{ opacity: 0.4, transform: 'translateY(-10px) scale(0.98)' }, { opacity: 1, transform: 'none' }];
    pop.animate(keys, { duration: 220, easing: 'cubic-bezier(0.2, 0, 0, 1)' });
  }

  // Files from the file manager, waiting for a device. Their paths go to the main window if none
  // is around ("Open Nhako Beam").
  let fromFileManager = $state<string[]>([]);
  const waiting = $derived(fromFileManager.length > 0 && app.staged.length > 0);
  let lastSendRequestAt = 0;
  $effect(() => {
    if (!app.native) return;
    let off: (() => void) | undefined;
    let gone = false;
    void onSendRequest(async (paths) => {
      const now = Date.now();
      // Windows Explorer launches one --send invocation per selected file in rapid succession:
      // append within 1.5s without waiting for prior stagePaths() to finish.
      const append = lastSendRequestAt > 0 && now - lastSendRequestAt < 1500;
      lastSendRequestAt = now;
      if (!append) app.clearStaged();
      const files = await app.stagePaths(paths);
      if (files.length) {
        fromFileManager = append ? [...new Set([...fromFileManager, ...paths])] : paths;
      } else if (!append) {
        fromFileManager = [];
      }
    }).then((u) => (gone ? u() : (off = u)), (e) => console.warn('"Send with Beam" is not connected:', message(e)));
    return () => {
      gone = true;
      off?.();
    };
  });

  function cancelWaiting() {
    app.clearStaged();
    fromFileManager = [];
  }

  async function sendTo(deviceId: string) {
    if (waiting) {
      app.sendTo(deviceId);
      fromFileManager = [];
      return;
    }
    const files = await app.pickFiles();
    if (files.length) app.sendTo(deviceId, files);
  }

  function openMain() {
    if (waiting) {
      const paths = fromFileManager;
      cancelWaiting();
      return void invoke('hand_to_main', { paths }).catch((e) => app.toast(message(e), 'danger'));
    }
    invoke('open_main').catch((e) => console.warn('Could not open the main window:', message(e)));
  }
  function acceptRequest(r: (typeof app.requests)[number]) {
    app.accept(r.id);
    if (r.text !== undefined) {
      if (isLink(r.text)) app.openLink(r.text);
      else app.copyText(r.text);
    }
  }
</script>

<svelte:window onfocus={() => { app.poke(); drop(); }} onpointerdown={() => app.poke()} onkeydown={() => app.poke()} />

<main class="pop" data-testid="popover" bind:this={pop}>
  <header class="head" in:springIn={{ y: -8 }}>
    <PixelBolt size={32} framed label="Beam" />
    <div class="who">
      <strong>{app.selfName || 'Beam'}</strong>
      <span class="muted">{status}</span>
    </div>
  </header>

  {#if !app.onboarded}
    <p class="note" in:springIn>{t('popover.finishSetup')}</p>
  {:else}
    {#if waiting}
      <section class="waiting" data-testid="pop-waiting" in:springIn={{ preset: 'bouncy', y: -12 }} out:quickOut={{ y: -8 }}>
        <FileStack files={app.staged} size={40} />
        <p>
          <strong>{t('popover.send.title', { what: app.stagedSummary })}</strong>
          <span class="muted">{devices.length ? t('popover.send.hint') : t('popover.send.none')}</span>
        </p>
        <IconButton icon="x" label={t('common.cancel')} size={18} testid="pop-waiting-cancel" onclick={cancelWaiting} />
      </section>
    {/if}

    {#each app.requests.slice(0, 2) as r (r.id)}
      <section class="request" animate:springFlip in:springIn={{ preset: 'bouncy', y: -12 }} out:quickOut={{ x: 24, y: 0 }}>
        <p>
          <strong>{t('incoming.title', { device: app.deviceName(r.deviceId) })}</strong>
          <span class="muted tabular">{summarize(r)}{r.text === undefined ? ` · ${formatBytes(r.totalBytes)}` : ''}</span>
        </p>
        <div class="request-actions">
          <Button variant="secondary" size="sm" sound="decline" onclick={() => app.decline(r.id)}>{t('incoming.decline')}</Button>
          <Button size="sm" sound="accept" onclick={() => acceptRequest(r)}>{t('incoming.accept')}</Button>
        </div>
      </section>
    {/each}

    <section class="block">
      <h2>{t('popover.devices')}</h2>
      {#if devices.length}
        <ul class="devices">
          {#each devices as d, i (d.id)}
            <li data-device={d.id} class:drop={dropOn === d.id} animate:springFlip in:springIn={{ delay: stagger(i), scale: 0.8, y: 0 }} out:quickOut>
              <DeviceOrb device={d} size={52} target={dropOn === d.id} onclick={() => sendTo(d.id)} testid="pop-device-{d.id}" />
            </li>
          {/each}
        </ul>
        {#if !waiting}<p class="hint muted">{t('popover.devices.hint')}</p>{/if}
      {:else}
        <p class="note muted" in:springIn>{t('home.empty.title')}</p>
      {/if}
    </section>

    <section class="block grow">
      <h2>{t('home.activity')}</h2>
      {#each moving as tr (tr.id)}
        <div animate:springFlip in:springIn={{ y: 16 }} out:quickOut={{ y: 8 }}>
          <TransferCard transfer={tr} />
        </div>
      {:else}
        <p class="note muted" in:springIn>{t('popover.quiet')}</p>
      {/each}
    </section>
  {/if}

  <footer>
    <Button full icon="arrow-square-out" testid="pop-open" onclick={openMain}>{t('popover.open')}</Button>
  </footer>
</main>

<Toasts />

<style>
  /* Only in the popover window: a bare body rule would also stop the main window scrolling. */
  :global(html[data-view='popover'] body) {
    overflow: hidden;
  }
  .pop {
    display: flex;
    flex-direction: column;
    gap: var(--space-5);
    height: 100vh;
    padding: var(--space-5);
    border: 1px solid var(--color-separator);
    background: var(--color-canvas);
  }
  .head {
    display: flex;
    align-items: center;
    gap: var(--space-3);
  }
  .who {
    display: grid;
    min-width: 0;
  }
  .who strong {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .who span {
    font-size: var(--type-footnote-size);
  }
  h2 {
    margin: 0 0 var(--space-3);
    font-size: var(--type-footnote-size);
    font-weight: 600;
    color: var(--color-text-secondary);
  }
  .block.grow {
    flex: 1;
    min-height: 0;
    overflow-y: auto;
  }
  .devices {
    list-style: none;
    margin: 0;
    padding: 0;
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    gap: var(--space-3) var(--space-2);
  }
  .devices li {
    display: grid;
    min-width: 0;
    justify-items: center;
    border-radius: var(--radius-md);
    transition: background-color var(--duration-fast) var(--ease-standard);
  }
  .devices li.drop {
    background: var(--color-accent-subtle);
  }
  /* An orb is wider than its circle, for its name. Here it takes its column, or the row runs off the window. */
  .devices :global(.orb) {
    width: 100%;
  }
  .devices :global(.name) {
    font-size: var(--type-caption-size);
    max-width: 76px;
  }
  .hint {
    margin: var(--space-3) 0 0;
    font-size: var(--type-footnote-size);
  }
  .note {
    margin: 0;
    font-size: var(--type-callout-size);
  }
  .request {
    display: grid;
    gap: var(--space-3);
    padding: var(--space-4);
    border-radius: var(--radius-lg);
    background: var(--color-surface);
    box-shadow: var(--elevation-2);
  }
  .request p {
    display: grid;
    margin: 0;
  }
  .request span {
    font-size: var(--type-footnote-size);
  }
  .waiting {
    display: flex;
    align-items: center;
    gap: var(--space-3);
    padding: var(--space-3) var(--space-3) var(--space-3) var(--space-4);
    border-radius: var(--radius-lg);
    background: var(--color-accent-subtle);
  }
  .waiting p {
    display: grid;
    flex: 1;
    min-width: 0;
    margin: 0;
  }
  .waiting strong {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .waiting span {
    font-size: var(--type-footnote-size);
  }
  .request-actions {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: var(--space-2);
  }
</style>
