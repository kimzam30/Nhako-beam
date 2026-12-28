<script lang="ts">
  import { app, prettyPath } from '../lib/state/app.svelte';
  import { canTrust } from '../lib/state/sendList';
  import { fileMenu as fileMenuSetting, keepRunning as keepRunningSetting, startAtLogin as startAtLoginSetting, type FileMenu } from '../lib/shell';
  import { prefs, type HomeStagePref, type MotionPref, type RoomThemePref, type SoundPref, type ThemePref } from '../lib/state/prefs.svelte';
  import { ROOM_THEMES } from '../lib/stage/roomThemes';
  import { t, type CopyKey } from '../lib/copy';
  import { springIn, quickOut, springFlip, stagger } from '../lib/motion/transitions';
  import DeviceOrb from '../components/DeviceOrb.svelte';
  import Button from '../components/Button.svelte';
  import Icon from '../components/Icon.svelte';
  import IconButton from '../components/IconButton.svelte';
  import PixelBolt from '../components/PixelBolt.svelte';
  import Segmented from '../components/Segmented.svelte';
  import Toggle from '../components/Toggle.svelte';
  import ConnectionSettings from '../components/ConnectionSettings.svelte';
  import type { WhoCanSend } from '../lib/engine/types';

  type SettingsTab = 'general' | 'devices' | 'appearance' | 'advanced';
  const TABS: { id: SettingsTab; label: CopyKey; icon: string }[] = [
    { id: 'general', label: 'settings.tab.general', icon: 'gear-six' },
    { id: 'devices', label: 'settings.tab.devices', icon: 'devices' },
    { id: 'appearance', label: 'settings.tab.appearance', icon: 'sparkle' },
    { id: 'advanced', label: 'settings.tab.advanced', icon: 'globe-hemisphere-west' },
  ];
  let activeTab = $state<SettingsTab>('general');
  let tabEls = $state<(HTMLButtonElement | null)[]>([]);

  function onTabKey(e: KeyboardEvent, idx: number) {
    let next = idx;
    if (e.key === 'ArrowRight') next = (idx + 1) % TABS.length;
    else if (e.key === 'ArrowLeft') next = (idx - 1 + TABS.length) % TABS.length;
    else if (e.key === 'Home') next = 0;
    else if (e.key === 'End') next = TABS.length - 1;
    else return;
    e.preventDefault();
    const target = TABS[next];
    if (target) {
      activeTab = target.id;
      tabEls[next]?.focus();
    }
  }

  const AUTO_LIMIT_OPTIONS = [
    { value: '0', label: t('settings.receive.autoLimit.unlimited') },
    { value: String(50 * 1024 * 1024), label: '50 MB' },
    { value: String(250 * 1024 * 1024), label: '250 MB' },
    { value: String(1024 * 1024 * 1024), label: '1 GB' },
  ];

  const nearbyUntrusted = $derived(app.devices.filter(canTrust));
  const trusted = $derived(app.devices.filter((d) => d.trusted));

  // Desktop app only: start at login and staying in the tray.
  let startAtLogin = $state(false);
  let keepRunning = $state(true);
  let fileMenu = $state<FileMenu>({ manager: null, on: false });
  $effect(() => {
    if (!app.native) return;
    startAtLoginSetting.get().then((v) => (startAtLogin = v), () => {});
    keepRunningSetting.get().then((v) => (keepRunning = v), () => {});
    fileMenuSetting.get().then((v) => (fileMenu = v), () => {});
  });

  async function change(setting: { set(on: boolean): Promise<unknown> }, on: boolean, undo: () => void) {
    try {
      await setting.set(on);
    } catch {
      undo();
      app.toast(t('settings.desktop.failed'), 'danger');
    }
  }

  let diagnosticsCopied = $state(false);
  async function copyDiagnostics() {
    if (!(await app.copyDiagnostics())) return;
    diagnosticsCopied = true;
    setTimeout(() => (diagnosticsCopied = false), 1600);
  }

  function back() {
    app.navigate('home');
  }

  // Tap-to-Rename modal (zero inline bolt auto-pop, zero Settings reflow).
  let renameOpen = $state(false);
  let draft = $state(app.selfName);
  const clean = $derived(draft.trim());
  const canSave = $derived(clean.length > 0 && clean !== app.selfName);

  function openRename() {
    draft = app.selfName;
    renameOpen = true;
  }
  function closeRename() {
    renameOpen = false;
  }
  function saveName() {
    if (!canSave) return;
    app.selfName = clean;
    draft = clean;
    renameOpen = false;
    app.persist();
    app.engine.renameSelf(clean);
  }
  function nameKey(e: KeyboardEvent) {
    if (e.key === 'Enter') {
      e.preventDefault();
      saveName();
    } else if (e.key === 'Escape') {
      e.stopPropagation();
      closeRename();
    }
  }
</script>

<svelte:window onkeydown={(e) => e.key === 'Escape' && !app.sheet && !renameOpen && back()} />

<section class="settings" data-testid="settings">
  <header class="bar">
    <IconButton icon="caret-left" label={t('settings.back')} size={24} testid="settings-back" onclick={back} />
    <h1>{t('settings.title')}</h1>
  </header>

  <div class="set-shell">
    <div class="tabs" role="tablist" aria-label={t('settings.title')}>
      {#each TABS as tab, i (tab.id)}
        <button
          bind:this={tabEls[i]}
          class="tab-pill"
          class:active={activeTab === tab.id}
          role="tab"
          aria-selected={activeTab === tab.id}
          tabindex={activeTab === tab.id ? 0 : -1}
          data-testid="settings-tab-{tab.id}"
          onclick={() => (activeTab = tab.id)}
          onkeydown={(e) => onTabKey(e, i)}
        >
          <Icon name={tab.icon} size={19} weight={activeTab === tab.id ? 'fill' : 'duotone'} />
          <span>{t(tab.label)}</span>
        </button>
      {/each}
    </div>

    <div class="sections" role="tabpanel">
    {#if activeTab === 'general'}
    <div class="identity-strip" in:springIn={{ delay: 0 }}>
      <PixelBolt size={44} label="Beam" />
      <div class="id-meta">
        <strong>{app.selfName || t('home.orb.you')}</strong>
        <span>{t('stage.circle')} · {t('devices.ready')}</span>
      </div>
    </div>
    <section class="group" in:springIn={{ delay: stagger(0) }}>
      <h2>{t('settings.section.device')}</h2>
      <div class="card">
        <button class="field link" onclick={openRename} data-testid="settings-name">
          <span>{t('settings.device.name')}</span>
          <span class="value rename-val">
            <strong>{app.selfName || t('home.orb.you')}</strong>
            <Icon name="caret-right" size={16} />
          </span>
        </button>
        <div class="sep"></div>
        <div class="field">
          <span>{t('settings.device.save')}</span>
          <button class="value" title={app.saveLocation} onclick={() => app.changeSaveLocation()} data-testid="settings-save">
            <Icon name="folder-open" size={18} />
            <span class="path">{prettyPath(app.saveLocation)}</span>
            <Icon name="caret-right" size={16} />
          </button>
        </div>
      </div>
    </section>

    <section class="group" in:springIn={{ delay: stagger(1) }}>
      <h2>{t('settings.section.receiving')}</h2>
      <div class="card stack">
        <div class="field col">
          <span>{t('settings.receive.who')}</span>
          <Segmented
            label={t('settings.receive.who')}
            testid="who-can-send"
            value={app.whoCanSend}
            onchange={(who) => void app.setWhoCanSend(who)}
            options={[
              { value: 'yourDevices' as WhoCanSend, label: t('settings.receive.who.yours'), icon: 'shield-check' },
              { value: 'everyoneNearby' as WhoCanSend, label: t('settings.receive.who.everyone'), icon: 'broadcast' },
            ]}
          />
          {#key app.whoCanSend}
            <span class="hint" data-testid="who-can-send-hint" in:springIn={{ preset: 'snappy', y: -4, scale: 1 }}>
              {t(app.whoCanSend === 'yourDevices' ? 'settings.receive.who.yours.hint' : 'settings.receive.who.everyone.hint')}
            </span>
          {/key}
        </div>
        <div class="field col">
          <span>{t('settings.receive.autoLimit')}</span>
          <Segmented
            label={t('settings.receive.autoLimit')}
            testid="auto-accept-limit"
            value={String(app.autoAcceptMaxBytes)}
            onchange={(v) => void app.setAutoAcceptMaxBytes(Number(v))}
            options={AUTO_LIMIT_OPTIONS}
          />
          <span class="hint">{t('settings.receive.autoLimit.hint')}</span>
        </div>
      </div>
    </section>

    {#if app.native}
      <section class="group" in:springIn={{ delay: stagger(2) }} data-testid="settings-desktop">
        <h2>{t('settings.section.desktop')}</h2>
        <div class="card">
          {#if !fileMenu.sandboxed}
            <Toggle
              bind:checked={startAtLogin}
              label={t('settings.desktop.startAtLogin')}
              hint={t('settings.desktop.startAtLogin.hint')}
              testid="start-at-login"
              onchange={(on) => change(startAtLoginSetting, on, () => (startAtLogin = !on))}
            />
            <div class="sep"></div>
          {/if}
          <Toggle
            bind:checked={keepRunning}
            label={t('settings.desktop.keepRunning')}
            hint={t('settings.desktop.keepRunning.hint')}
            testid="keep-running"
            onchange={(on) => change(keepRunningSetting, on, () => (keepRunning = !on))}
          />
          {#if fileMenu.manager}
            <div class="sep"></div>
            <Toggle
              bind:checked={fileMenu.on}
              label={t(fileMenu.manager === 'explorer' ? 'settings.desktop.fileMenu.explorer' : 'settings.desktop.fileMenu.files')}
              hint={t(fileMenu.manager === 'explorer' ? 'settings.desktop.fileMenu.explorer.hint' : 'settings.desktop.fileMenu.files.hint')}
              testid="file-menu"
              onchange={(on) => change(fileMenuSetting, on, () => (fileMenu.on = !on))}
            />
          {/if}
        </div>
      </section>
    {/if}
    {/if}

    {#if activeTab === 'devices'}
    <section class="group" in:springIn={{ delay: stagger(0) }}>
      <div class="group-bar">
        <div>
          <h2>{t('settings.trusted.title')}</h2>
          {#if app.circleSync}
            {@const cs = app.circleSync}
            <p class="muted" style="margin: 2px 0 0; font-size: 12px;">
              {#if cs.syncing}
                {t('settings.circle.checking', { total: cs.total })}
              {:else if cs.total > 0 && cs.reached === cs.total}
                {t('settings.circle.allSynced', { reached: cs.reached, total: cs.total })}
              {:else if cs.reached > 0}
                {t('settings.circle.partial', { reached: cs.reached, total: cs.total, offline: cs.total - cs.reached })}
              {:else if cs.total > 0}
                {t('settings.circle.noneReached')}
              {/if}
            </p>
          {/if}
        </div>
        {#if trusted.length > 0 && app.engine.syncCircle}
          <Button
            variant="secondary"
            size="sm"
            icon="arrows-clockwise"
            testid="sync-circle"
            loading={app.circleSync?.syncing === true}
            onclick={() => app.syncCircle()}
          >
            {app.circleSync?.syncing ? t('settings.circle.syncing') : t('settings.circle.sync')}
          </Button>
        {/if}
      </div>
      <div class="card">
        {#each trusted as d, i (d.id)}
          <div class="device" animate:springFlip out:quickOut={{ x: -24, y: 0 }} data-testid="trusted-{d.id}">
            {#if i > 0}<div class="sep"></div>{/if}
            <div class="device-row">
              <DeviceOrb device={d} size={40} showName={false} />
              <div class="device-text">
                <strong>{d.name}</strong>
                <span class="muted tabular">{d.fingerprint}</span>
              </div>
              <IconButton icon="trash" label="{t('settings.trusted.remove')} {d.name}" tone="danger" testid="remove-{d.id}" onclick={() => { app.sheet = { kind: 'confirmRemove', deviceId: d.id }; }} />
            </div>
            <Toggle checked={d.autoAccept} label={t('settings.trusted.autoAccept')} testid="auto-{d.id}" onchange={(v) => app.engine.setAutoAccept(d.id, v)} />
          </div>
        {:else}
          <p class="muted empty">{t('settings.trusted.empty')}</p>
        {/each}
      </div>
      {#if nearbyUntrusted.length}
        <!-- Devices here right now that aren't yours yet: trusting one asks the other to agree. -->
        <h3 class="sub-h" in:springIn={{ y: 6 }}>{t('settings.trusted.nearby')}</h3>
        <div class="card">
          {#each nearbyUntrusted as d, i (d.id)}
            <div class="device" animate:springFlip in:springIn={{ delay: stagger(i), y: 8 }} out:quickOut={{ x: -24, y: 0 }} data-testid="nearby-{d.id}">
              {#if i > 0}<div class="sep"></div>{/if}
              <div class="device-row">
                <DeviceOrb device={d} size={40} showName={false} />
                <div class="device-text">
                  <strong>{d.name}</strong>
                  <span class="muted tabular">{d.fingerprint}</span>
                </div>
                <Button variant="secondary" size="sm" icon="handshake" testid="settings-trust-{d.id}" onclick={() => app.askTrust(d.id)}>{t('send.choose.trust')}</Button>
              </div>
            </div>
          {/each}
        </div>
      {/if}
    </section>
    {/if}

    {#if activeTab === 'advanced'}
    <section class="group" in:springIn={{ delay: stagger(0) }}>
      <h2>{t('settings.section.connection')}</h2>
      <div class="card lan">
        <Toggle
          checked={app.lanDiscovery}
          label={t('settings.network.lan')}
          hint="Find devices on the same Wi-Fi"
          testid="lan-discovery"
          onchange={async (on) => {
            if (!(await app.setLanDiscovery(on))) app.lanDiscovery = !on;
          }}
        />
      </div>
      <div class="card stack">
        <ConnectionSettings />
      </div>
    </section>
    {/if}

    {#if activeTab === 'appearance'}
    <section class="group" in:springIn={{ delay: stagger(0) }}>
      <h2>{t('settings.section.appearance')}</h2>
      <div class="card stack">
        <div class="field col">
          <span>{t('settings.stage.title')}</span>
          <Segmented
            label={t('settings.stage.title')}
            testid="home-stage"
            bind:value={prefs.homeStage}
            onchange={() => prefs.save()}
            options={[
              { value: 'simple' as HomeStagePref, label: t('settings.stage.simple'), icon: 'lightning' },
              { value: 'room' as HomeStagePref, label: t('settings.stage.room'), icon: 'moon' },
            ]}
          />
          <span class="hint">{t('settings.stage.hint')}</span>
        </div>
        {#if prefs.homeStage === 'room'}
        <div class="field col">
          <span>{t('settings.room.title')}</span>
          <div class="room-theme-grid" data-testid="room-person">
            {#each ROOM_THEMES as room (room.id)}
              <button
                class="room-thumb"
                class:active={prefs.roomPerson === room.id}
                onclick={() => { prefs.roomPerson = room.id; prefs.save(); }}
                data-testid="room-theme-{room.id}"
              >
                <img src={room.land} alt={room.label} loading="lazy" />
                <span>{room.label}</span>
              </button>
            {/each}
          </div>
          <span class="hint">{t('settings.room.note')}</span>
        </div>
        {/if}
        <div class="field col">
          <span>{t('settings.appearance.theme')}</span>
          <Segmented
            label={t('settings.appearance.theme')}
            testid="theme"
            bind:value={prefs.theme}
            onchange={() => prefs.save()}
            options={[
              { value: 'system' as ThemePref, label: t('settings.appearance.theme.system'), icon: 'circle-half' },
              { value: 'light' as ThemePref, label: t('settings.appearance.theme.light'), icon: 'sun' },
              { value: 'dark' as ThemePref, label: t('settings.appearance.theme.dark'), icon: 'moon' },
            ]}
          />
        </div>
        <div class="field col">
          <span>{t('settings.appearance.motion')}</span>
          <Segmented
            label={t('settings.appearance.motion')}
            testid="motion"
            bind:value={prefs.motion}
            onchange={() => prefs.save()}
            options={[
              { value: 'system' as MotionPref, label: t('settings.appearance.motion.system') },
              { value: 'full' as MotionPref, label: t('settings.appearance.motion.full') },
              { value: 'reduced' as MotionPref, label: t('settings.appearance.motion.reduced') },
            ]}
          />
          <span class="hint">{t('settings.appearance.motion.hint')}</span>
        </div>
        <div class="field col">
          <span>{t('settings.appearance.sounds')}</span>
          <Segmented
            label={t('settings.appearance.sounds')}
            testid="sounds"
            bind:value={prefs.sounds}
            onchange={() => prefs.save()}
            options={[
              { value: 'loud' as SoundPref, label: t('settings.appearance.sounds.loud'), icon: 'speaker-high' },
              { value: 'soft' as SoundPref, label: t('settings.appearance.sounds.soft'), icon: 'speaker-low' },
              { value: 'off' as SoundPref, label: t('settings.appearance.sounds.off'), icon: 'speaker-slash' },
            ]}
          />
          <span class="hint">{t('settings.appearance.sounds.hint')}</span>
        </div>
      </div>
    </section>
    {/if}

    {#if activeTab === 'advanced'}
    <section class="group" in:springIn={{ delay: stagger(1) }}>
      <h2>{t('settings.about.title')}</h2>
      <div class="card">
        <div class="field"><span>{t('settings.about.version', { version: app.version || '2.0.0' })}</span></div>
        {#if app.update}
          <div class="sep"></div>
          {#if app.updateState.kind === 'downloading'}
            {@const pct = app.updateState.totalBytes > 0 ? Math.min(100, Math.round((app.updateState.doneBytes / app.updateState.totalBytes) * 100)) : 0}
            <div class="field update" data-testid="settings-update">
              <span>{t('update.downloading', { version: app.update.version, pct })}</span>
              <span class="muted tabular">{pct}%</span>
            </div>
          {:else if app.updateState.kind === 'ready'}
            <button class="field link update" onclick={() => app.installUpdate()} data-testid="settings-update" in:springIn={{ y: 6 }}>
              <span>{t('update.ready', { version: app.update.version })}</span>
              <span class="update-go">{t('update.install')}<Icon name="caret-right" size={16} weight="bold" /></span>
            </button>
          {:else if app.updateState.kind === 'installing'}
            <div class="field update" data-testid="settings-update">
              <span>{t('update.installing', { version: app.update.version })}</span>
            </div>
          {:else if app.updateState.kind === 'failed'}
            <button class="field link update" onclick={() => app.startUpdate()} data-testid="settings-update" in:springIn={{ y: 6 }}>
              <span>{t('update.failed')}</span>
              <span class="update-go">{t('update.retry')}<Icon name="arrow-clockwise" size={16} weight="bold" /></span>
            </button>
          {:else}
            <button class="field link update" onclick={() => app.startUpdate()} data-testid="settings-update" in:springIn={{ y: 6 }}>
              <span>{t('update.available', { version: app.update.version })}</span>
              <span class="update-go">{t('update.download')}<Icon name={app.update.assetUrl ? 'download-simple' : 'arrow-square-out'} size={16} weight="bold" /></span>
            </button>
          {/if}
        {/if}
        {#if app.updateCheck !== null}
          <div class="sep"></div>
          <button
            class="field link"
            disabled={app.updateCheckStatus === 'checking'}
            onclick={() => app.checkUpdateNow()}
            data-testid="check-update-now"
          >
            <span>{t('settings.about.checkNow')}</span>
            <span class="muted">
              {#if app.updateCheckStatus === 'checking'}
                {t('settings.about.checking')}
              {:else if app.updateCheckStatus === 'upToDate'}
                {t('settings.about.upToDate')}
              {:else if app.updateCheckStatus === 'error'}
                {t('settings.about.checkFailed')}
              {:else}
                <Icon name="arrow-clockwise" size={16} />
              {/if}
            </span>
          </button>
          <div class="sep"></div>
          <Toggle
            checked={app.updateCheck}
            label={t('settings.about.updates')}
            hint={t('settings.about.updates.hint')}
            testid="update-check"
            onchange={async (on) => {
              if (!(await app.setUpdateCheck(on))) app.updateCheck = !on;
            }}
          />
        {/if}
        {#if app.fingerprint}
          <div class="sep"></div>
          <div class="field"><span>{t('settings.about.fingerprint')}</span><span class="muted tabular" data-testid="fingerprint">{app.fingerprint}</span></div>
        {/if}
        <div class="sep"></div>
        <button class="field link" onclick={() => app.navigate('licenses')} data-testid="open-licenses">
          <span>{t('settings.about.licenses')}</span>
          <Icon name="caret-right" size={16} />
        </button>
        <div class="sep"></div>
        <button class="field link" onclick={copyDiagnostics} data-testid="copy-diagnostics">
          <span class="two-line">
            <span>{t('settings.about.diagnostics')}</span>
            <span class="hint">{t('settings.about.diagnostics.hint')}</span>
          </span>
          <Icon name={diagnosticsCopied ? 'check' : 'copy'} size={18} weight="duotone" />
        </button>
      </div>
    </section>
    {/if}
    </div>
  </div>

  {#if renameOpen}
    <div class="rename-backdrop" role="presentation" onclick={closeRename}>
      <div class="rename-modal" role="dialog" aria-modal="true" aria-labelledby="rename-modal-title" tabindex="-1" onclick={(e) => e.stopPropagation()} onkeydown={nameKey}>
        <h3 id="rename-modal-title">Rename this device</h3>
        <!-- svelte-ignore a11y_autofocus -->
        <input
          class="rename-input"
          bind:value={draft}
          maxlength="32"
          autofocus
          placeholder={t('settings.device.name')}
          aria-label={t('settings.device.name')}
          data-testid="settings-name-input"
        />
        <div class="rename-actions">
          <Button variant="secondary" size="sm" onclick={closeRename}>{t('send.cancel')}</Button>
          <Button variant="primary" size="sm" disabled={!canSave} onclick={saveName} testid="settings-name-save">{t('settings.device.name.save')}</Button>
        </div>
      </div>
    </div>
  {/if}
</section>

<style>
  .settings {
    max-width: 900px;
    margin: 0 auto;
    padding: var(--space-5) var(--space-5) calc(var(--space-9) + env(safe-area-inset-bottom));
  }
  .bar {
    display: flex;
    align-items: center;
    gap: var(--space-2);
    margin: 0 0 var(--space-4) calc(var(--space-3) * -1);
  }
  .set-shell {
    display: grid;
    grid-template-columns: 250px minmax(0, 1fr);
    gap: var(--space-6);
    align-items: start;
  }
  .tabs {
    display: flex;
    flex-direction: column;
    gap: 6px;
    position: sticky;
    top: var(--space-4);
    padding-right: var(--space-4);
    border-right: 1px solid var(--color-separator);
  }
  .tab-pill {
    min-width: 0;
    width: 100%;
    display: inline-flex;
    align-items: center;
    justify-content: flex-start;
    gap: 12px;
    padding: 12px 14px;
    border: 0;
    border-radius: 14px;
    background: transparent;
    color: var(--color-text-secondary);
    font-size: var(--type-body-size);
    font-weight: 600;
    cursor: pointer;
    transition: background-color var(--duration-fast) ease, color var(--duration-fast) ease;
  }
  .tab-pill span {
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .tab-pill:hover {
    background: var(--color-fill);
    color: var(--color-text-primary);
  }
  .tab-pill.active {
    background: var(--color-accent-subtle);
    color: var(--color-accent-text);
  }
  @media (max-width: 720px) {
    .settings {
      max-width: 640px;
    }
    .set-shell {
      grid-template-columns: minmax(0, 1fr);
      gap: var(--space-4);
    }
    .tabs {
      position: static;
      display: grid;
      grid-template-columns: repeat(4, minmax(0, 1fr));
      gap: 4px;
      padding-right: 0;
      border-right: 0;
      padding-bottom: 6px;
      border-bottom: 1px solid var(--color-separator);
    }
    .tab-pill {
      flex-direction: column;
      justify-content: center;
      gap: 3px;
      padding: 7px 2px;
      font-size: 11px;
    }
  }
  .identity-strip {
    display: flex;
    align-items: center;
    gap: var(--space-3);
    padding: var(--space-3) var(--space-4);
    border-radius: var(--radius-lg);
    background: var(--color-surface);
    box-shadow: var(--elevation-1);
  }
  .identity-strip .id-meta {
    display: flex;
    flex-direction: column;
    min-width: 0;
  }
  .identity-strip .id-meta strong {
    font-size: var(--type-headline-size);
    font-weight: 700;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .identity-strip .id-meta span {
    font-size: var(--type-footnote-size);
    color: var(--color-text-secondary);
  }
  .room-theme-grid {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 10px;
  }
  @media (max-width: 480px) {
    .room-theme-grid {
      grid-template-columns: repeat(2, minmax(0, 1fr));
    }
  }
  .room-thumb {
    position: relative;
    aspect-ratio: 16 / 10;
    border: 0;
    padding: 0;
    border-radius: var(--radius-md);
    overflow: hidden;
    cursor: pointer;
    background: #0a0c12;
    box-shadow: var(--elevation-1);
    transition: transform 150ms ease, box-shadow 150ms ease;
  }
  .room-thumb:hover {
    transform: translateY(-2px);
  }
  .room-thumb.active {
    box-shadow: 0 0 0 2.5px #ffd447, var(--elevation-2);
  }
  .room-thumb img {
    width: 100%;
    height: 100%;
    object-fit: cover;
    display: block;
  }
  .room-thumb span {
    position: absolute;
    left: 0;
    right: 0;
    bottom: 0;
    padding: 4px 6px;
    background: rgba(8, 10, 16, 0.78);
    color: #fff;
    font-size: 11px;
    font-weight: 700;
    text-align: center;
  }
  .tab-pill:focus-visible {
    outline: 2px solid var(--color-focus-ring);
    outline-offset: 2px;
  }
  .group-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-3);
    margin-bottom: var(--space-3);
  }
  .group-bar h2 {
    margin: 0 0 0 var(--space-2);
  }
  h1 {
    font-size: var(--type-title1-size);
    line-height: var(--type-title1-line);
    font-weight: var(--type-title1-weight);
    letter-spacing: var(--type-title1-tracking);
  }
  .sections {
    display: grid;
    /* One column as wide as the screen: a long row wraps inside it instead of widening the page. */
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-7);
  }
  .sub-h {
    margin: var(--space-5) 0 var(--space-3) var(--space-2);
    font-size: var(--type-footnote-size);
    font-weight: 600;
    color: var(--color-text-secondary);
  }
  .group h2 {
    margin: 0 0 var(--space-3) var(--space-2);
    font-size: var(--type-footnote-size);
    font-weight: 600;
    color: var(--color-text-secondary);
  }
  .card {
    padding: 0;
    border-radius: var(--radius-lg);
    background: transparent;
    box-shadow: none;
  }
  .card.lan {
    margin-bottom: var(--space-3);
  }
  .update {
    color: var(--color-accent-text);
    font-weight: 600;
  }
  .update-go {
    display: inline-flex;
    align-items: center;
    gap: var(--space-1);
  }
  .field.link {
    width: 100%;
    color: inherit;
    text-align: left;
  }
  .field.link :global(svg) {
    color: var(--color-text-tertiary);
  }
  .card.stack {
    display: grid;
    gap: var(--space-3);
    padding: 0;
  }
  .sep {
    height: 4px;
    background: transparent;
  }
  .field {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-4);
    min-height: var(--size-control-lg);
    padding: var(--space-2) var(--space-3);
    border-radius: 14px;
    transition: background-color var(--duration-fast) ease;
  }
  .field:hover {
    background: var(--color-fill);
  }
  .field.col {
    display: grid;
    gap: var(--space-3);
    min-height: 0;
  }
  .rename-val strong {
    color: var(--color-accent-text);
    font-weight: 600;
  }
  .rename-backdrop {
    position: fixed;
    inset: 0;
    z-index: 60;
    background: rgba(0, 0, 0, 0.62);
    backdrop-filter: blur(4px);
    display: grid;
    place-items: center;
    padding: var(--space-5);
  }
  .rename-modal {
    width: min(100%, 380px);
    padding: 20px;
    border-radius: 22px;
    background: var(--color-surface-raised);
    box-shadow: var(--elevation-3);
    display: grid;
    gap: 14px;
  }
  .rename-modal h3 {
    margin: 0;
    font-size: var(--type-headline-size);
    font-weight: 700;
  }
  .rename-input {
    width: 100%;
    padding: 10px 14px;
    border: 0;
    border-radius: 12px;
    background: var(--color-surface-sunken);
    color: var(--color-text-primary);
    font-size: var(--type-body-size);
    box-sizing: border-box;
  }
  .rename-input:focus {
    outline: none;
    box-shadow: inset 0 0 0 2px var(--color-accent);
  }
  .rename-actions {
    display: flex;
    justify-content: flex-end;
    gap: 8px;
  }
  .value {
    display: inline-flex;
    align-items: center;
    gap: var(--space-2);
    min-width: 0;
    color: var(--color-text-secondary);
  }
  .path {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .device {
    display: grid;
  }
  .device-row {
    display: flex;
    align-items: center;
    gap: var(--space-4);
    padding-top: var(--space-3);
  }
  .device-row :global(.orb) {
    width: auto;
  }
  .device-text {
    flex: 1;
    display: grid;
    min-width: 0;
  }
  .device-text span {
    font-size: var(--type-footnote-size);
  }
  .empty {
    padding: var(--space-4) 0;
    font-size: var(--type-callout-size);
  }
  .hint {
    font-size: var(--type-footnote-size);
    color: var(--color-text-secondary);
  }
  .two-line {
    display: grid;
    gap: var(--space-1);
    padding-block: var(--space-3);
  }
</style>
