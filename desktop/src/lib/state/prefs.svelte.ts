// User preferences that change how the UI looks, moves and sounds.
// Theme and motion follow the system by default, with an in-app override. Sounds are soft by default.

export type ThemePref = 'system' | 'light' | 'dark';
export type MotionPref = 'system' | 'full' | 'reduced';
export type SoundPref = 'loud' | 'soft' | 'off';
export type HomeStagePref = 'simple' | 'room';
export type RoomThemePref = 'boy' | 'girl' | 'gamer' | 'sunset' | 'midnight' | 'devdesk';

const KEY = 'nhako.prefs.v1';

type Saved = { theme: ThemePref; motion: MotionPref; sounds: SoundPref; homeStage: HomeStagePref; roomPerson: RoomThemePref; roomPicked: string[] | null; bubbleOrder: string[]; roomBindings: Record<string, Record<string, string>> };
const DEFAULTS: Saved = { theme: 'system', motion: 'system', sounds: 'soft', homeStage: 'simple', roomPerson: 'gamer', roomPicked: null, bubbleOrder: [], roomBindings: {} };

function load(): Saved {
  try {
    const raw = localStorage.getItem(KEY);
    if (raw) {
      const saved = { ...DEFAULTS, ...JSON.parse(raw) };
      // Sounds was an on/off switch before Loud, Soft and Off.
      if (typeof saved.sounds === 'boolean') saved.sounds = saved.sounds ? 'soft' : 'off';
      return saved;
    }
  } catch {
    // Storage can be blocked; defaults are fine.
  }
  return DEFAULTS;
}

class Prefs {
  theme = $state<ThemePref>('system');
  motion = $state<MotionPref>('system');
  sounds = $state<SoundPref>('soft');
  /** Simple device orbs by default, or the optional Lofi Room. */
  homeStage = $state<HomeStagePref>('simple');
  /** Which Lofi Room theme is shown in Home's room. */
  roomPerson = $state<RoomThemePref>('gamer');
  /** The devices you picked for the room; null until you first tick one (it fills up by itself till then). */
  roomPicked = $state<string[] | null>(null);
  /** Custom user-rearranged order of device bubbles in Simple Stage. */
  bubbleOrder = $state<string[]>([]);
  /** Per-room item-to-device bindings (`roomId -> (anchorId -> deviceId)`). */
  roomBindings = $state<Record<string, Record<string, string>>>({});
  systemReduced = $state(false);
  systemDark = $state(false);

  reducedMotion = $derived(this.motion === 'reduced' || (this.motion === 'system' && this.systemReduced));
  dark = $derived(this.theme === 'dark' || (this.theme === 'system' && this.systemDark));

  init(): void {
    const saved = load();
    this.theme = saved.theme;
    this.motion = saved.motion;
    this.sounds = saved.sounds;
    this.homeStage = saved.homeStage === 'room' ? 'room' : 'simple';
    this.roomPerson = saved.roomPerson;
    this.roomPicked = saved.roomPicked;
    this.bubbleOrder = Array.isArray(saved.bubbleOrder) ? saved.bubbleOrder : [];
    this.roomBindings = saved.roomBindings && typeof saved.roomBindings === 'object' ? saved.roomBindings : {};
    const rm = matchMedia('(prefers-reduced-motion: reduce)');
    const dm = matchMedia('(prefers-color-scheme: dark)');
    this.systemReduced = rm.matches;
    this.systemDark = dm.matches;
    // The tray popover is a second window on the same storage: follow changes made in the other.
    addEventListener('storage', (e) => {
      if (e.key !== KEY) return;
      const next = load();
      this.theme = next.theme;
      this.homeStage = next.homeStage === 'room' ? 'room' : 'simple';
      this.roomPerson = next.roomPerson;
      this.roomPicked = next.roomPicked;
      this.bubbleOrder = Array.isArray(next.bubbleOrder) ? next.bubbleOrder : [];
      this.roomBindings = next.roomBindings && typeof next.roomBindings === 'object' ? next.roomBindings : {};
      this.motion = next.motion;
      this.sounds = next.sounds;
    });
    rm.addEventListener('change', (e) => (this.systemReduced = e.matches));
    dm.addEventListener('change', (e) => (this.systemDark = e.matches));
  }

  setRoomBinding(roomId: string, anchorId: string, deviceId: string | null): void {
    const nextAll: Record<string, Record<string, string>> = { ...this.roomBindings };
    const roomMap: Record<string, string> = { ...(nextAll[roomId] ?? {}) };
    if (deviceId) {
      for (const [k, v] of Object.entries(roomMap)) {
        if (v === deviceId) delete roomMap[k];
      }
      roomMap[anchorId] = deviceId;
    } else {
      delete roomMap[anchorId];
    }
    if (Object.keys(roomMap).length === 0) delete nextAll[roomId];
    else nextAll[roomId] = roomMap;
    this.roomBindings = nextAll;
    this.save();
  }

  save(): void {
    try {
      localStorage.setItem(
        KEY,
        JSON.stringify({
          theme: this.theme,
          motion: this.motion,
          sounds: this.sounds,
          homeStage: this.homeStage,
          roomPerson: this.roomPerson,
          roomPicked: this.roomPicked,
          bubbleOrder: this.bubbleOrder,
          roomBindings: this.roomBindings,
        }),
      );
    } catch {
      // Ignore: prefs just will not persist.
    }
  }
}

export const prefs = new Prefs();
