<script lang="ts">
  // Blip-style incoming auto-popup (380 x 360, bottom-right, desktop app only):
  // shows incoming file/photo/text previews with Accept/Decline, morphs smoothly into live
  // TransferCard progress once accepted (or auto-accepted), and destroys itself when idle.
  import { invoke } from '@tauri-apps/api/core';
  import { app } from './lib/state/app.svelte';
  import { prefs } from './lib/state/prefs.svelte';
  import { listenForTaps } from './lib/sounds.svelte';
  import { t } from './lib/copy';
  import { springIn, quickOut, springFlip } from './lib/motion/transitions';
  import IconButton from './components/IconButton.svelte';
  import IncomingCard from './components/IncomingCard.svelte';
  import PixelBolt from './components/PixelBolt.svelte';
  import Sheets from './components/Sheets.svelte';
  import Toasts from './components/Toasts.svelte';
  import TransferCard from './components/TransferCard.svelte';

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

  const incoming = $derived(app.requests);
  const receiving = $derived(app.visibleTransfers.filter((tr) => tr.direction === 'receive').slice(0, 2));
  const hasActive = $derived(
    incoming.length > 0 ||
      receiving.some((tr) => tr.status === 'waiting' || tr.status === 'connecting' || tr.status === 'transferring' || tr.status === 'reconnecting' || tr.status === 'paused'),
  );
  const hasAnything = $derived(incoming.length > 0 || receiving.length > 0);

  let seenActivity = $state(false);
  $effect(() => {
    if (hasAnything) seenActivity = true;
  });

  // Auto-close once everything has been declined/dismissed or finished (6s grace for Open/Show in folder),
  // or if the engine loaded with nothing left to show (e.g. withdrawn before WebView booted).
  $effect(() => {
    if (hasActive || app.sheet) return;
    if (seenActivity) {
      // 2.5s grace when empty so clicking Accept never races against TransferChanged arriving from Rust.
      const ms = hasAnything ? 6000 : 2500;
      const timer = setTimeout(() => closePopup(), ms);
      return () => clearTimeout(timer);
    }
    if (app.engineReady && !hasAnything) {
      const timer = setTimeout(() => closePopup(), 2500);
      return () => clearTimeout(timer);
    }
  });

  function closePopup() {
    invoke('close_incoming').catch(() => {});
  }

  function openMain() {
    invoke('close_incoming').catch(() => {});
    invoke('open_main').catch(() => {});
  }
</script>

<main class="popup" data-testid="incoming-popup">
  <header class="head">
    <div class="brand">
      <PixelBolt size={22} />
      <strong>Beam</strong>
    </div>
    <div class="actions">
      <IconButton icon="arrow-square-out" label={t('popover.open')} size={18} testid="incoming-open-main" onclick={openMain} />
      <IconButton icon="x" label={t('transfer.dismiss')} size={18} testid="incoming-close" onclick={closePopup} />
    </div>
  </header>

  <div class="body">
    {#each incoming as req (req.id)}
      <div animate:springFlip in:springIn={{ y: 12 }} out:quickOut={{ y: -8 }}>
        <IncomingCard request={req} />
      </div>
    {/each}
    {#each receiving as tr (tr.id)}
      <div animate:springFlip in:springIn={{ y: 12 }} out:quickOut={{ y: -8 }}>
        <TransferCard transfer={tr} />
      </div>
    {/each}
    {#if !hasAnything}
      <p class="muted empty">{t('popover.quiet')}</p>
    {/if}
  </div>
</main>

<Sheets />
<Toasts />

<style>
  :global(html[data-view='incoming'] body) {
    overflow: hidden;
  }
  .popup {
    display: flex;
    flex-direction: column;
    gap: var(--space-3);
    height: 100vh;
    padding: var(--space-4);
    border: 1px solid var(--color-separator);
    background: var(--color-canvas);
  }
  .head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2);
  }
  .brand {
    display: flex;
    align-items: center;
    gap: var(--space-2);
    font-size: var(--type-headline-size);
    color: var(--color-text-primary);
  }
  .actions {
    display: flex;
    align-items: center;
    gap: 2px;
  }
  .body {
    flex: 1;
    min-height: 0;
    overflow-y: auto;
    display: flex;
    flex-direction: column;
    gap: var(--space-3);
  }
  .empty {
    margin: auto;
    font-size: var(--type-callout-size);
  }
</style>
