<script lang="ts">
  // Lightweight animated pixel-bolt launch intro (zero WebGL / Three.js overhead).
  // The Svelte twin of android/.../ui/components/SplashIntro.kt.
  import { onMount } from 'svelte';
  import { brand } from '../lib/tokens';
  import { prefs } from '../lib/state/prefs.svelte';
  import { playSound } from '../lib/sounds.svelte';
  import { easeExit } from '../lib/motion/transitions';
  import PixelBolt from './PixelBolt.svelte';

  let { ondone }: { ondone: () => void } = $props();

  let cover = $state(1);
  const HOLD_MS = 640;
  const FADE_MS = 220;

  onMount(() => {
    const reduced = prefs.reducedMotion;
    let start = 0;
    let frame = 0;
    const soundTimer = setTimeout(() => playSound('intro'), reduced ? 0 : 260);
    function tick(now: number) {
      if (!start) start = now;
      const t = now - start;
      const hold = reduced ? 0 : HOLD_MS;
      const fade = reduced ? 180 : FADE_MS;
      cover = 1 - easeExit(Math.min(1, Math.max(0, (t - hold) / fade)));
      if (t < hold + fade) frame = requestAnimationFrame(tick);
      else ondone();
    }
    frame = requestAnimationFrame(tick);
    return () => {
      clearTimeout(soundTimer);
      cancelAnimationFrame(frame);
    };
  });
</script>

<div class="intro" style:opacity={cover} style:--blue={brand.blue} aria-hidden="true">
  <div class="lockup">
    <PixelBolt size={120} intro label="Beam" testid="intro-mascot" />
    <div class="wordmark">
      <span class="name">Beam</span>
      <span class="by">by Nhako</span>
    </div>
  </div>
</div>

<style>
  .intro {
    position: fixed;
    inset: 0;
    z-index: calc(var(--z-tooltip) + 1);
    display: grid;
    place-items: center;
    background: var(--blue);
    pointer-events: none;
  }
  .lockup {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 14px;
    color: #ffffff;
  }
  .wordmark {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 2px;
    animation: word-in 420ms 120ms ease both;
  }
  :global([data-reduced='true']) .wordmark {
    animation: none;
  }
  .name {
    font-size: 28px;
    font-weight: 800;
    letter-spacing: -0.025em;
  }
  .by {
    font-size: 13px;
    font-weight: 500;
    opacity: 0.86;
  }
  @keyframes word-in {
    from {
      opacity: 0;
      transform: translateY(8px);
    }
    to {
      opacity: 1;
      transform: translateY(0);
    }
  }
</style>
