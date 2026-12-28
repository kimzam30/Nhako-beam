<script lang="ts">
  // Lightweight animated smiling pixel-bolt (replaces heavy Three.js / mascot.glb).
  // Renders the real star-free pixelated Beam mascot at < 4 KB with zero WebGL overhead
  // and an optional precisely measured silhouette-hugging glow (zero circular halo).
  interface Props {
    size?: number;
    intro?: boolean;
    framed?: boolean;
    glow?: boolean;
    status?: 'idle' | 'sending' | 'receiving' | 'done';
    label?: string;
    testid?: string;
  }

  let { size = 120, intro = false, framed = false, glow = false, status = 'idle', label = 'Beam', testid }: Props = $props();

  const uid = $props.id();
  const glowColors = $derived(
    status === 'sending'
      ? { outer: '#429BFF', tight: '#A8D8FF' }
      : status === 'receiving'
        ? { outer: '#22C997', tight: '#99F6E4' }
        : status === 'done'
          ? { outer: '#4ADE80', tight: '#BBF7D0' }
          : { outer: '#FFD447', tight: '#FFF08A' },
  );
  // Exact measured outer silhouette of the 44x48 Pixel-Bolt (1:1 with Android PixelBoltMascot.kt)
  const SILHOUETTE =
    'M21 1 H45 L46 4 L48 5 V8 L44 13 L41 18 H46 L48 21 V24 L43 30 L37 37 L29 46 L27 48 H22 L21 46 V41 L24 31 H14 L11 26 V24 L15 15 L19 5 L20 2 Z';
</script>

<span
  class="pixel-bolt"
  class:bolt-intro={intro}
  class:bolt-glow={glow && !framed}
  data-status={status}
  style:width="{size}px"
  style:height="{size}px"
  role={label ? 'img' : undefined}
  aria-label={label || undefined}
  aria-hidden={label ? undefined : 'true'}
  data-testid={testid}
>
  {#if framed}
    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024" width={size} height={size}>
      <defs>
        <linearGradient id="pb-base" x1="0.18" y1="0" x2="0.82" y2="1">
          <stop offset="0" stop-color="#54a3ff" />
          <stop offset="0.45" stop-color="#1e62eb" />
          <stop offset="1" stop-color="#092485" />
        </linearGradient>
        <radialGradient id="pb-gold" cx="0.52" cy="0.5" r="0.44">
          <stop offset="0" stop-color="#ffe066" stop-opacity="0.50" />
          <stop offset="1" stop-color="#ffaa2b" stop-opacity="0" />
        </radialGradient>
        <linearGradient id="pb-rim" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stop-color="#ffffff" stop-opacity="0.92" />
          <stop offset="0.38" stop-color="#ffffff" stop-opacity="0.14" />
          <stop offset="1" stop-color="#a8d8ff" stop-opacity="0.64" />
        </linearGradient>
      </defs>
      <rect x="64" y="64" width="896" height="896" rx="212" fill="url(#pb-base)" />
      <rect x="64" y="64" width="896" height="896" rx="212" fill="url(#pb-gold)" />
      <g transform="translate(86 146) scale(15.2)" shape-rendering="crispEdges">
        <path fill="#7a3010" d="M21 1h24v1h-24zM20 2h1v1h-1zM45 2h1v1h-1zM19 3h1v1h-1zM45 3h1v1h-1zM19 4h1v1h-1zM45 4h2v1h-2zM19 5h1v1h-1zM44 5h1v1h-1zM47 5h1v1h-1zM18 6h1v1h-1zM44 6h1v1h-1zM47 6h1v1h-1zM18 7h1v1h-1zM43 7h1v1h-1zM47 7h1v1h-1zM17 8h1v1h-1zM42 8h1v1h-1zM46 8h1v1h-1zM17 9h1v1h-1zM24 9h2v1h-2zM34 9h2v1h-2zM42 9h1v1h-1zM45 9h1v1h-1zM17 10h1v1h-1zM23 10h1v1h-1zM25 10h2v1h-2zM33 10h1v1h-1zM35 10h2v1h-2zM41 10h1v1h-1zM45 10h1v1h-1zM16 11h1v1h-1zM23 11h4v1h-4zM33 11h4v1h-4zM41 11h1v1h-1zM44 11h1v1h-1zM16 12h1v1h-1zM23 12h4v1h-4zM33 12h4v1h-4zM40 12h1v1h-1zM44 12h1v1h-1zM15 13h1v1h-1zM24 13h2v1h-2zM34 13h2v1h-2zM39 13h1v1h-1zM43 13h1v1h-1zM15 14h1v1h-1zM39 14h1v1h-1zM42 14h1v1h-1zM15 15h1v1h-1zM38 15h1v1h-1zM42 15h1v1h-1zM14 16h1v1h-1zM28 16h1v1h-1zM31 16h1v1h-1zM38 16h1v1h-1zM41 16h1v1h-1zM14 17h1v1h-1zM29 17h2v1h-2zM38 17h1v1h-1zM41 17h1v1h-1zM14 18h1v1h-1zM38 18h7v1h-7zM13 19h1v1h-1zM45 19h1v1h-1zM13 20h1v1h-1zM46 20h1v1h-1zM12 21h1v1h-1zM45 21h3v1h-3zM12 22h1v1h-1zM44 22h1v1h-1zM12 23h1v1h-1zM44 23h1v1h-1zM11 24h1v1h-1zM43 24h1v1h-1zM47 24h1v1h-1zM11 25h1v1h-1zM42 25h1v1h-1zM46 25h1v1h-1zM11 26h1v1h-1zM41 26h1v1h-1zM45 26h1v1h-1zM12 27h1v1h-1zM40 27h1v1h-1zM44 27h1v1h-1zM13 28h11v1h-11zM39 28h1v1h-1zM44 28h1v1h-1zM13 29h1v1h-1zM24 29h1v1h-1zM38 29h1v1h-1zM43 29h1v1h-1zM13 30h1v1h-1zM24 30h1v1h-1zM37 30h1v1h-1zM42 30h1v1h-1zM14 31h11v1h-11zM37 31h1v1h-1zM41 31h1v1h-1zM24 32h1v1h-1zM36 32h1v1h-1zM40 32h1v1h-1zM24 33h1v1h-1zM35 33h1v1h-1zM39 33h1v1h-1zM23 34h1v1h-1zM34 34h1v1h-1zM38 34h1v1h-1zM23 35h1v1h-1zM33 35h1v1h-1zM37 35h1v1h-1zM23 36h1v1h-1zM32 36h1v1h-1zM37 36h1v1h-1zM22 37h1v1h-1zM31 37h1v1h-1zM36 37h1v1h-1zM22 38h1v1h-1zM30 38h1v1h-1zM35 38h1v1h-1zM22 39h1v1h-1zM29 39h1v1h-1zM34 39h1v1h-1zM22 40h1v1h-1zM29 40h1v1h-1zM33 40h1v1h-1zM21 41h1v1h-1zM28 41h1v1h-1zM32 41h1v1h-1zM21 42h1v1h-1zM27 42h1v1h-1zM31 42h1v1h-1zM21 43h1v1h-1zM26 43h1v1h-1zM30 43h1v1h-1zM21 44h1v1h-1zM25 44h1v1h-1zM29 44h1v1h-1zM21 45h1v1h-1zM24 45h1v1h-1zM29 45h1v1h-1zM21 46h1v1h-1zM23 46h1v1h-1zM28 46h1v1h-1zM22 47h1v1h-1zM27 47h1v1h-1z" />
        <path fill="#fff08a" d="M21 2h24v1h-24zM20 3h1v1h-1zM20 4h1v1h-1zM20 5h1v1h-1zM19 6h1v1h-1zM19 7h1v1h-1zM18 8h1v1h-1zM18 9h1v1h-1zM18 10h1v1h-1zM17 11h1v1h-1zM17 12h1v1h-1zM16 13h1v1h-1zM16 14h1v1h-1zM16 15h1v1h-1zM15 16h1v1h-1zM15 17h1v1h-1zM15 18h1v1h-1zM14 19h1v1h-1zM38 19h7v1h-7zM14 20h1v1h-1zM13 21h1v1h-1zM13 22h1v1h-1zM13 23h1v1h-1zM12 24h1v1h-1zM25 29h1v1h-1zM25 30h1v1h-1zM25 31h1v1h-1zM25 32h1v1h-1zM25 33h1v1h-1zM24 34h1v1h-1zM24 35h1v1h-1zM24 36h1v1h-1zM23 37h1v1h-1zM23 38h1v1h-1zM23 39h1v1h-1zM23 40h1v1h-1zM22 41h1v1h-1zM22 42h1v1h-1zM22 43h1v1h-1zM22 44h1v1h-1z" />
        <path fill="#ffd93b" d="M21 3h23v1h-23zM21 4h23v1h-23zM21 5h22v1h-22zM20 6h4v1h-4zM26 6h16v1h-16zM20 7h3v1h-3zM26 7h16v1h-16zM19 8h4v1h-4zM25 8h16v1h-16zM19 9h3v1h-3zM26 9h8v1h-8zM36 9h5v1h-5zM19 10h3v1h-3zM27 10h6v1h-6zM37 10h3v1h-3zM18 11h4v1h-4zM27 11h6v1h-6zM37 11h2v1h-2zM18 12h3v1h-3zM27 12h6v1h-6zM37 12h2v1h-2zM17 13h4v1h-4zM23 13h1v1h-1zM26 13h8v1h-8zM36 13h2v1h-2zM17 14h3v1h-3zM24 14h12v1h-12zM17 15h3v1h-3zM22 15h16v1h-16zM16 16h4v1h-4zM22 16h6v1h-6zM29 16h2v1h-2zM32 16h6v1h-6zM16 17h3v1h-3zM22 17h7v1h-7zM31 17h7v1h-7zM16 18h3v1h-3zM21 18h17v1h-17zM15 19h3v1h-3zM21 19h17v1h-17zM15 20h3v1h-3zM20 20h24v1h-24zM14 21h4v1h-4zM20 21h24v1h-24zM14 22h3v1h-3zM20 22h15v1h-15zM37 22h6v1h-6zM14 23h3v1h-3zM19 23h15v1h-15zM36 23h6v1h-6zM13 24h4v1h-4zM19 24h15v1h-15zM36 24h5v1h-5zM13 25h20v1h-20zM35 25h5v1h-5zM24 26h9v1h-9zM35 26h4v1h-4zM25 27h7v1h-7zM34 27h4v1h-4zM25 28h7v1h-7zM34 28h3v1h-3zM26 29h5v1h-5zM33 29h4v1h-4zM26 30h5v1h-5zM33 30h3v1h-3zM26 31h4v1h-4zM32 31h3v1h-3zM26 32h4v1h-4zM32 32h2v1h-2zM26 33h3v1h-3zM31 33h2v1h-2zM25 34h4v1h-4zM31 34h1v1h-1zM25 35h3v1h-3zM30 35h1v1h-1zM25 36h3v1h-3zM24 37h3v1h-3zM24 38h3v1h-3zM24 39h2v1h-2zM24 40h3v1h-3zM23 41h3v1h-3zM23 42h2v1h-2zM23 43h1v1h-1z" />
        <path fill="#f2b51f" d="M44 3h1v1h-1zM44 4h1v1h-1zM43 5h1v1h-1zM42 6h2v1h-2zM42 7h1v1h-1zM41 8h1v1h-1zM41 9h1v1h-1zM40 10h1v1h-1zM39 11h2v1h-2zM39 12h1v1h-1zM38 13h1v1h-1zM44 20h2v1h-2zM44 21h1v1h-1zM43 22h1v1h-1zM42 23h2v1h-2zM41 24h2v1h-2zM12 25h1v1h-1zM40 25h2v1h-2zM12 26h12v1h-12zM39 26h2v1h-2zM13 27h12v1h-12zM38 27h2v1h-2zM24 28h1v1h-1zM37 28h2v1h-2zM37 29h1v1h-1zM36 30h1v1h-1zM35 31h2v1h-2zM34 32h2v1h-2zM33 33h2v1h-2zM32 34h2v1h-2zM31 35h2v1h-2zM30 36h2v1h-2zM29 37h2v1h-2zM29 38h1v1h-1zM28 39h1v1h-1zM27 40h2v1h-2zM26 41h2v1h-2zM25 42h2v1h-2zM24 43h2v1h-2zM23 44h2v1h-2zM22 45h2v1h-2zM22 46h1v1h-1z" />
        <path fill="#ff8a2a" d="M45 5h2v1h-2zM45 6h2v1h-2zM44 7h2v1h-2zM43 8h2v1h-2zM43 9h2v1h-2zM42 10h2v1h-2zM42 11h2v1h-2zM41 12h2v1h-2zM40 13h2v1h-2zM40 14h2v1h-2zM39 15h2v1h-2zM39 16h2v1h-2zM45 22h3v1h-3zM45 23h2v1h-2zM44 24h2v1h-2zM43 25h2v1h-2zM42 26h2v1h-2zM41 27h3v1h-3zM40 28h3v1h-3zM14 29h10v1h-10zM39 29h3v1h-3zM38 30h3v1h-3zM38 31h2v1h-2zM37 32h2v1h-2zM36 33h2v1h-2zM35 34h2v1h-2zM34 35h3v1h-3zM33 36h3v1h-3zM32 37h3v1h-3zM31 38h3v1h-3zM30 39h3v1h-3zM30 40h2v1h-2zM29 41h2v1h-2zM28 42h2v1h-2zM27 43h2v1h-2zM26 44h3v1h-3zM25 45h3v1h-3zM24 46h3v1h-3zM23 47h4v1h-4z" />
        <path fill="#fff7c2" d="M24 6h2v1h-2zM23 7h3v1h-3zM23 8h2v1h-2zM22 9h2v1h-2zM22 10h1v1h-1zM22 11h1v1h-1zM21 12h2v1h-2zM21 13h2v1h-2zM20 14h1v1h-1zM20 15h2v1h-2zM20 16h2v1h-2zM19 17h3v1h-3zM19 18h2v1h-2zM18 19h3v1h-3zM18 20h2v1h-2zM18 21h2v1h-2zM17 22h3v1h-3zM35 22h2v1h-2zM17 23h2v1h-2zM34 23h2v1h-2zM17 24h2v1h-2zM34 24h2v1h-2zM33 25h2v1h-2zM33 26h2v1h-2zM32 27h2v1h-2zM32 28h2v1h-2zM31 29h2v1h-2zM31 30h2v1h-2zM30 31h2v1h-2zM30 32h2v1h-2zM29 33h2v1h-2zM29 34h2v1h-2zM28 35h2v1h-2zM28 36h2v1h-2zM27 37h2v1h-2zM27 38h2v1h-2zM26 39h2v1h-2z" />
        <path fill="#e0661a" d="M46 7h1v1h-1zM45 8h1v1h-1zM44 10h1v1h-1zM43 12h1v1h-1zM42 13h1v1h-1zM41 15h1v1h-1zM39 17h2v1h-2zM47 23h1v1h-1zM46 24h1v1h-1zM45 25h1v1h-1zM44 26h1v1h-1zM43 28h1v1h-1zM42 29h1v1h-1zM14 30h10v1h-10zM41 30h1v1h-1zM40 31h1v1h-1zM39 32h1v1h-1zM38 33h1v1h-1zM37 34h1v1h-1zM36 36h1v1h-1zM35 37h1v1h-1zM34 38h1v1h-1zM33 39h1v1h-1zM32 40h1v1h-1zM31 41h1v1h-1zM30 42h1v1h-1zM29 43h1v1h-1zM28 45h1v1h-1zM27 46h1v1h-1z" />
        <path fill="#ffffff" d="M24 10h1v1h-1zM34 10h1v1h-1z" />
        <path fill="#ff9a6b" d="M21 14h3v1h-3zM36 14h3v1h-3z" />
      </g>
      <rect x="69" y="69" width="886" height="886" rx="207" fill="none" stroke="url(#pb-rim)" stroke-width="8" />
    </svg>
  {:else}
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox={glow ? '0 -8 58 66' : '8 0 44 50'}
      width={size}
      height={size}
      style:overflow="visible"
    >
      {#if glow}
        <defs>
          <path id="pb-sil-{uid}" d={SILHOUETTE} />
          <filter id="pb-glow-{uid}" x="-60%" y="-60%" width="220%" height="220%">
            <feGaussianBlur in="SourceGraphic" stdDeviation="2.4" result="inner" />
            <feGaussianBlur in="SourceGraphic" stdDeviation="5.8" result="outer" />
            <feMerge>
              <feMergeNode in="outer" />
              <feMergeNode in="inner" />
            </feMerge>
          </filter>
        </defs>
        <use href="#pb-sil-{uid}" fill={glowColors.outer} opacity="0.56" filter="url(#pb-glow-{uid})" />
        <use href="#pb-sil-{uid}" fill={glowColors.tight} opacity="0.34" filter="url(#pb-glow-{uid})" />
      {/if}
      <g shape-rendering="crispEdges">
      <path fill="#7a3010" d="M21 1h24v1h-24zM20 2h1v1h-1zM45 2h1v1h-1zM19 3h1v1h-1zM45 3h1v1h-1zM19 4h1v1h-1zM45 4h2v1h-2zM19 5h1v1h-1zM44 5h1v1h-1zM47 5h1v1h-1zM18 6h1v1h-1zM44 6h1v1h-1zM47 6h1v1h-1zM18 7h1v1h-1zM43 7h1v1h-1zM47 7h1v1h-1zM17 8h1v1h-1zM42 8h1v1h-1zM46 8h1v1h-1zM17 9h1v1h-1zM24 9h2v1h-2zM34 9h2v1h-2zM42 9h1v1h-1zM45 9h1v1h-1zM17 10h1v1h-1zM23 10h1v1h-1zM25 10h2v1h-2zM33 10h1v1h-1zM35 10h2v1h-2zM41 10h1v1h-1zM45 10h1v1h-1zM16 11h1v1h-1zM23 11h4v1h-4zM33 11h4v1h-4zM41 11h1v1h-1zM44 11h1v1h-1zM16 12h1v1h-1zM23 12h4v1h-4zM33 12h4v1h-4zM40 12h1v1h-1zM44 12h1v1h-1zM15 13h1v1h-1zM24 13h2v1h-2zM34 13h2v1h-2zM39 13h1v1h-1zM43 13h1v1h-1zM15 14h1v1h-1zM39 14h1v1h-1zM42 14h1v1h-1zM15 15h1v1h-1zM38 15h1v1h-1zM42 15h1v1h-1zM14 16h1v1h-1zM28 16h1v1h-1zM31 16h1v1h-1zM38 16h1v1h-1zM41 16h1v1h-1zM14 17h1v1h-1zM29 17h2v1h-2zM38 17h1v1h-1zM41 17h1v1h-1zM14 18h1v1h-1zM38 18h7v1h-7zM13 19h1v1h-1zM45 19h1v1h-1zM13 20h1v1h-1zM46 20h1v1h-1zM12 21h1v1h-1zM45 21h3v1h-3zM12 22h1v1h-1zM44 22h1v1h-1zM12 23h1v1h-1zM44 23h1v1h-1zM11 24h1v1h-1zM43 24h1v1h-1zM47 24h1v1h-1zM11 25h1v1h-1zM42 25h1v1h-1zM46 25h1v1h-1zM11 26h1v1h-1zM41 26h1v1h-1zM45 26h1v1h-1zM12 27h1v1h-1zM40 27h1v1h-1zM44 27h1v1h-1zM13 28h11v1h-11zM39 28h1v1h-1zM44 28h1v1h-1zM13 29h1v1h-1zM24 29h1v1h-1zM38 29h1v1h-1zM43 29h1v1h-1zM13 30h1v1h-1zM24 30h1v1h-1zM37 30h1v1h-1zM42 30h1v1h-1zM14 31h11v1h-11zM37 31h1v1h-1zM41 31h1v1h-1zM24 32h1v1h-1zM36 32h1v1h-1zM40 32h1v1h-1zM24 33h1v1h-1zM35 33h1v1h-1zM39 33h1v1h-1zM23 34h1v1h-1zM34 34h1v1h-1zM38 34h1v1h-1zM23 35h1v1h-1zM33 35h1v1h-1zM37 35h1v1h-1zM23 36h1v1h-1zM32 36h1v1h-1zM37 36h1v1h-1zM22 37h1v1h-1zM31 37h1v1h-1zM36 37h1v1h-1zM22 38h1v1h-1zM30 38h1v1h-1zM35 38h1v1h-1zM22 39h1v1h-1zM29 39h1v1h-1zM34 39h1v1h-1zM22 40h1v1h-1zM29 40h1v1h-1zM33 40h1v1h-1zM21 41h1v1h-1zM28 41h1v1h-1zM32 41h1v1h-1zM21 42h1v1h-1zM27 42h1v1h-1zM31 42h1v1h-1zM21 43h1v1h-1zM26 43h1v1h-1zM30 43h1v1h-1zM21 44h1v1h-1zM25 44h1v1h-1zM29 44h1v1h-1zM21 45h1v1h-1zM24 45h1v1h-1zM29 45h1v1h-1zM21 46h1v1h-1zM23 46h1v1h-1zM28 46h1v1h-1zM22 47h1v1h-1zM27 47h1v1h-1z" />
      <path fill="#fff08a" d="M21 2h24v1h-24zM20 3h1v1h-1zM20 4h1v1h-1zM20 5h1v1h-1zM19 6h1v1h-1zM19 7h1v1h-1zM18 8h1v1h-1zM18 9h1v1h-1zM18 10h1v1h-1zM17 11h1v1h-1zM17 12h1v1h-1zM16 13h1v1h-1zM16 14h1v1h-1zM16 15h1v1h-1zM15 16h1v1h-1zM15 17h1v1h-1zM15 18h1v1h-1zM14 19h1v1h-1zM38 19h7v1h-7zM14 20h1v1h-1zM13 21h1v1h-1zM13 22h1v1h-1zM13 23h1v1h-1zM12 24h1v1h-1zM25 29h1v1h-1zM25 30h1v1h-1zM25 31h1v1h-1zM25 32h1v1h-1zM25 33h1v1h-1zM24 34h1v1h-1zM24 35h1v1h-1zM24 36h1v1h-1zM23 37h1v1h-1zM23 38h1v1h-1zM23 39h1v1h-1zM23 40h1v1h-1zM22 41h1v1h-1zM22 42h1v1h-1zM22 43h1v1h-1zM22 44h1v1h-1z" />
      <path fill="#ffd93b" d="M21 3h23v1h-23zM21 4h23v1h-23zM21 5h22v1h-22zM20 6h4v1h-4zM26 6h16v1h-16zM20 7h3v1h-3zM26 7h16v1h-16zM19 8h4v1h-4zM25 8h16v1h-16zM19 9h3v1h-3zM26 9h8v1h-8zM36 9h5v1h-5zM19 10h3v1h-3zM27 10h6v1h-6zM37 10h3v1h-3zM18 11h4v1h-4zM27 11h6v1h-6zM37 11h2v1h-2zM18 12h3v1h-3zM27 12h6v1h-6zM37 12h2v1h-2zM17 13h4v1h-4zM23 13h1v1h-1zM26 13h8v1h-8zM36 13h2v1h-2zM17 14h3v1h-3zM24 14h12v1h-12zM17 15h3v1h-3zM22 15h16v1h-16zM16 16h4v1h-4zM22 16h6v1h-6zM29 16h2v1h-2zM32 16h6v1h-6zM16 17h3v1h-3zM22 17h7v1h-7zM31 17h7v1h-7zM16 18h3v1h-3zM21 18h17v1h-17zM15 19h3v1h-3zM21 19h17v1h-17zM15 20h3v1h-3zM20 20h24v1h-24zM14 21h4v1h-4zM20 21h24v1h-24zM14 22h3v1h-3zM20 22h15v1h-15zM37 22h6v1h-6zM14 23h3v1h-3zM19 23h15v1h-15zM36 23h6v1h-6zM13 24h4v1h-4zM19 24h15v1h-15zM36 24h5v1h-5zM13 25h20v1h-20zM35 25h5v1h-5zM24 26h9v1h-9zM35 26h4v1h-4zM25 27h7v1h-7zM34 27h4v1h-4zM25 28h7v1h-7zM34 28h3v1h-3zM26 29h5v1h-5zM33 29h4v1h-4zM26 30h5v1h-5zM33 30h3v1h-3zM26 31h4v1h-4zM32 31h3v1h-3zM26 32h4v1h-4zM32 32h2v1h-2zM26 33h3v1h-3zM31 33h2v1h-2zM25 34h4v1h-4zM31 34h1v1h-1zM25 35h3v1h-3zM30 35h1v1h-1zM25 36h3v1h-3zM24 37h3v1h-3zM24 38h3v1h-3zM24 39h2v1h-2zM24 40h3v1h-3zM23 41h3v1h-3zM23 42h2v1h-2zM23 43h1v1h-1z" />
      <path fill="#f2b51f" d="M44 3h1v1h-1zM44 4h1v1h-1zM43 5h1v1h-1zM42 6h2v1h-2zM42 7h1v1h-1zM41 8h1v1h-1zM41 9h1v1h-1zM40 10h1v1h-1zM39 11h2v1h-2zM39 12h1v1h-1zM38 13h1v1h-1zM44 20h2v1h-2zM44 21h1v1h-1zM43 22h1v1h-1zM42 23h2v1h-2zM41 24h2v1h-2zM12 25h1v1h-1zM40 25h2v1h-2zM12 26h12v1h-12zM39 26h2v1h-2zM13 27h12v1h-12zM38 27h2v1h-2zM24 28h1v1h-1zM37 28h2v1h-2zM37 29h1v1h-1zM36 30h1v1h-1zM35 31h2v1h-2zM34 32h2v1h-2zM33 33h2v1h-2zM32 34h2v1h-2zM31 35h2v1h-2zM30 36h2v1h-2zM29 37h2v1h-2zM29 38h1v1h-1zM28 39h1v1h-1zM27 40h2v1h-2zM26 41h2v1h-2zM25 42h2v1h-2zM24 43h2v1h-2zM23 44h2v1h-2zM22 45h2v1h-2zM22 46h1v1h-1z" />
      <path fill="#ff8a2a" d="M45 5h2v1h-2zM45 6h2v1h-2zM44 7h2v1h-2zM43 8h2v1h-2zM43 9h2v1h-2zM42 10h2v1h-2zM42 11h2v1h-2zM41 12h2v1h-2zM40 13h2v1h-2zM40 14h2v1h-2zM39 15h2v1h-2zM39 16h2v1h-2zM45 22h3v1h-3zM45 23h2v1h-2zM44 24h2v1h-2zM43 25h2v1h-2zM42 26h2v1h-2zM41 27h3v1h-3zM40 28h3v1h-3zM14 29h10v1h-10zM39 29h3v1h-3zM38 30h3v1h-3zM38 31h2v1h-2zM37 32h2v1h-2zM36 33h2v1h-2zM35 34h2v1h-2zM34 35h3v1h-3zM33 36h3v1h-3zM32 37h3v1h-3zM31 38h3v1h-3zM30 39h3v1h-3zM30 40h2v1h-2zM29 41h2v1h-2zM28 42h2v1h-2zM27 43h2v1h-2zM26 44h3v1h-3zM25 45h3v1h-3zM24 46h3v1h-3zM23 47h4v1h-4z" />
      <path fill="#fff7c2" d="M24 6h2v1h-2zM23 7h3v1h-3zM23 8h2v1h-2zM22 9h2v1h-2zM22 10h1v1h-1zM22 11h1v1h-1zM21 12h2v1h-2zM21 13h2v1h-2zM20 14h1v1h-1zM20 15h2v1h-2zM20 16h2v1h-2zM19 17h3v1h-3zM19 18h2v1h-2zM18 19h3v1h-3zM18 20h2v1h-2zM18 21h2v1h-2zM17 22h3v1h-3zM35 22h2v1h-2zM17 23h2v1h-2zM34 23h2v1h-2zM17 24h2v1h-2zM34 24h2v1h-2zM33 25h2v1h-2zM33 26h2v1h-2zM32 27h2v1h-2zM32 28h2v1h-2zM31 29h2v1h-2zM31 30h2v1h-2zM30 31h2v1h-2zM30 32h2v1h-2zM29 33h2v1h-2zM29 34h2v1h-2zM28 35h2v1h-2zM28 36h2v1h-2zM27 37h2v1h-2zM27 38h2v1h-2zM26 39h2v1h-2z" />
      <path fill="#e0661a" d="M46 7h1v1h-1zM45 8h1v1h-1zM44 10h1v1h-1zM43 12h1v1h-1zM42 13h1v1h-1zM41 15h1v1h-1zM39 17h2v1h-2zM47 23h1v1h-1zM46 24h1v1h-1zM45 25h1v1h-1zM44 26h1v1h-1zM43 28h1v1h-1zM42 29h1v1h-1zM14 30h10v1h-10zM41 30h1v1h-1zM40 31h1v1h-1zM39 32h1v1h-1zM38 33h1v1h-1zM37 34h1v1h-1zM36 36h1v1h-1zM35 37h1v1h-1zM34 38h1v1h-1zM33 39h1v1h-1zM32 40h1v1h-1zM31 41h1v1h-1zM30 42h1v1h-1zM29 43h1v1h-1zM28 45h1v1h-1zM27 46h1v1h-1z" />
      <path fill="#ffffff" d="M24 10h1v1h-1zM34 10h1v1h-1z" />
      <path fill="#ff9a6b" d="M21 14h3v1h-3zM36 14h3v1h-3z" />
      </g>
    </svg>
  {/if}
</span>

<style>
  .pixel-bolt {
    display: inline-grid;
    place-items: center;
    flex-shrink: 0;
  }
  .pixel-bolt.bolt-intro {
    animation: bolt-pop 640ms cubic-bezier(0.34, 1.4, 0.64, 1) both;
  }
  :global([data-reduced='true']) .pixel-bolt.bolt-intro {
    animation: none;
  }
  @keyframes bolt-pop {
    0% {
      opacity: 0;
      transform: translateY(20px) scale(0.76);
    }
    60% {
      opacity: 1;
      transform: translateY(-5px) scale(1.05);
    }
    100% {
      opacity: 1;
      transform: translateY(0) scale(1);
    }
  }
</style>
