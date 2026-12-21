import '@fontsource-variable/inter';
import './styles/app.css';
import { mount } from 'svelte';
import App from './App.svelte';
import Popover from './Popover.svelte';
import IncomingPopup from './IncomingPopup.svelte';
import { app } from './lib/state/app.svelte';
import { haptics } from './lib/haptics.svelte';
import { sounds } from './lib/sounds.svelte';

const target = document.getElementById('app');
if (!target) throw new Error('Missing #app');

// Dev only: lets Playwright speed up the mock engine and read state. Stripped from builds.
if (import.meta.env.DEV) Object.assign(window, { __nhako: { app, haptics, sounds } });

// The tray popover and incoming auto-popup are the same app in small secondary windows (src-tauri/src/popover.rs).
const view = new URLSearchParams(location.search).get('view');
if (view === 'popover' || view === 'incoming') document.documentElement.dataset.view = view;
// While the window is hidden (in the tray, minimized), every endless CSS animation holds still:
// the room's rain and breath, pulses and spinners would otherwise keep the CPU and GPU awake.
const hold = () => document.documentElement.classList.toggle('hidden-app', document.hidden);
document.addEventListener('visibilitychange', hold);
hold();
const Root = view === 'popover' ? Popover : view === 'incoming' ? IncomingPopup : App;
export default mount(Root, { target });
