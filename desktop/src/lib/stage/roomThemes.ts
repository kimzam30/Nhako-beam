import type { RoomThemePref } from '../state/prefs.svelte';

export interface RoomItemAnchor {
  id: string;
  label: string;
  /** Percentage coordinates (0..100) measured directly on the room art. */
  l: number;
  t: number;
  w: number;
  h: number;
  tagTop?: boolean;
}

export interface RoomThemeDef {
  id: RoomThemePref;
  label: string;
  land: string;
  port: string;
  itemsLand: RoomItemAnchor[];
  itemsPort: RoomItemAnchor[];
}

export const ROOM_THEMES: RoomThemeDef[] = [
  {
    id: 'gamer',
    label: 'Bright Gamer',
    land: '/room-themes/gamer-land.webp',
    port: '/room-themes/gamer-port.webp',
    itemsLand: [
      { id: 'pc', label: 'Dual PC', l: 75, t: 41, w: 14, h: 16, tagTop: true },
      { id: 'lava', label: 'Lava Lamp', l: 24, t: 38, w: 4, h: 15, tagTop: true },
      { id: 'teddy', label: 'Teddy Bear', l: 21, t: 51, w: 6, h: 11 },
      { id: 'arcade', label: 'Mini Arcade', l: 87, t: 42, w: 12, h: 42, tagTop: true },
      { id: 'speaker', label: 'Speaker', l: 64, t: 50, w: 3, h: 7, tagTop: true },
      { id: 'tank', label: 'Aquarium', l: 1, t: 74, w: 20, h: 22, tagTop: true },
      { id: 'handheld', label: 'Handheld', l: 45, t: 87, w: 8, h: 11, tagTop: true },
    ],
    itemsPort: [
      { id: 'pc', label: 'Dual PC', l: 64, t: 49, w: 21, h: 10, tagTop: true },
      { id: 'lava', label: 'Lava Lamp', l: 22, t: 38, w: 6, h: 10, tagTop: true },
      { id: 'teddy', label: 'Teddy Bear', l: 27, t: 53, w: 9, h: 7 },
      { id: 'arcade', label: 'Mini Arcade', l: 83, t: 50, w: 16, h: 27, tagTop: true },
      { id: 'tank', label: 'Aquarium', l: 2, t: 80, w: 40, h: 16, tagTop: true },
      { id: 'handheld', label: 'Handheld', l: 46, t: 90, w: 15, h: 8, tagTop: true },
    ],
  },
  {
    id: 'boy',
    label: 'Lofi Boy',
    land: '/room-themes/boy-land.webp',
    port: '/room-themes/boy-port.webp',
    itemsLand: [
      { id: 'pc', label: 'Monitor', l: 69, t: 37, w: 17, h: 18, tagTop: true },
      { id: 'lava', label: 'Lava Lamp', l: 7, t: 41, w: 4, h: 18, tagTop: true },
      { id: 'tab', label: 'Drawing Tab', l: 68, t: 55, w: 10, h: 9 },
      { id: 'speaker', label: 'Speaker', l: 94, t: 55, w: 5, h: 11, tagTop: true },
      { id: 'phone', label: 'Phone', l: 81, t: 69, w: 6, h: 5, tagTop: true },
      { id: 'cat', label: 'Sleeping Cat', l: 22, t: 84, w: 14, h: 13, tagTop: true },
    ],
    itemsPort: [
      { id: 'pc', label: 'Monitor', l: 18, t: 47, w: 34, h: 10, tagTop: true },
      { id: 'phones', label: 'Headphones', l: 14, t: 30, w: 8, h: 7, tagTop: true },
      { id: 'tab', label: 'Drawing Tab', l: 11, t: 57, w: 14, h: 6 },
      { id: 'cat', label: 'Sleeping Cat', l: 60, t: 80, w: 25, h: 8, tagTop: true },
      { id: 'handheld', label: 'Handheld', l: 17, t: 89, w: 12, h: 8, tagTop: true },
    ],
  },
  {
    id: 'girl',
    label: 'Lofi Girl',
    land: '/room-themes/girl-land.webp',
    port: '/room-themes/girl-port.webp',
    itemsLand: [
      { id: 'laptop', label: 'Laptop', l: 81, t: 48, w: 11, h: 13, tagTop: true },
      { id: 'teddy', label: 'Teddy Bear', l: 33, t: 50, w: 6, h: 11, tagTop: true },
      { id: 'tab', label: 'Drawing Tab', l: 67, t: 51, w: 10, h: 11, tagTop: true },
      { id: 'matcha', label: 'Matcha', l: 47, t: 78, w: 5, h: 9, tagTop: true },
      { id: 'cat', label: 'Calico Cat', l: 35, t: 83, w: 12, h: 12, tagTop: true },
      { id: 'handheld', label: 'Handheld', l: 73, t: 88, w: 9, h: 8, tagTop: true },
    ],
    itemsPort: [
      { id: 'laptop', label: 'Laptop', l: 60, t: 49, w: 18, h: 8, tagTop: true },
      { id: 'teddy', label: 'Plushies', l: 2, t: 26, w: 15, h: 7 },
      { id: 'tab', label: 'Drawing Tab', l: 43, t: 55, w: 16, h: 5, tagTop: true },
      { id: 'cat', label: 'Calico Cat', l: 59, t: 78, w: 25, h: 9, tagTop: true },
      { id: 'handheld', label: 'Handheld', l: 73, t: 86, w: 20, h: 7, tagTop: true },
    ],
  },
  {
    id: 'sunset',
    label: 'Sunset Retro',
    land: '/room-themes/sunset-land.webp',
    port: '/room-themes/sunset-port.webp',
    itemsLand: [
      { id: 'crt', label: 'Retro CRT', l: 58, t: 46, w: 13, h: 19, tagTop: true },
      { id: 'laptop', label: 'Laptop', l: 19, t: 50, w: 14, h: 13, tagTop: true },
      { id: 'pad', label: 'Gamepad', l: 80, t: 62, w: 8, h: 6, tagTop: true },
      { id: 'lantern', label: 'Brass Lantern', l: 4, t: 60, w: 8, h: 22, tagTop: true },
    ],
    itemsPort: [
      { id: 'crt', label: 'Retro CRT', l: 58, t: 42, w: 16, h: 10, tagTop: true },
      { id: 'laptop', label: 'Laptop', l: 16, t: 44, w: 16, h: 7, tagTop: true },
      { id: 'lantern', label: 'Brass Lantern', l: 1, t: 55, w: 12, h: 10 },
      { id: 'handheld', label: 'Handheld', l: 5, t: 80, w: 22, h: 9, tagTop: true },
    ],
  },
  {
    id: 'midnight',
    label: 'Midnight Blinds',
    land: '/room-themes/midnight-land.webp',
    port: '/room-themes/midnight-port.webp',
    itemsLand: [
      { id: 'pc', label: 'Monitor', l: 64, t: 43, w: 16, h: 21, tagTop: true },
      { id: 'orb', label: 'Amber Orb', l: 53, t: 52, w: 7, h: 11, tagTop: true },
      { id: 'phones', label: 'Headphones', l: 38, t: 36, w: 7, h: 17, tagTop: true },
      { id: 'tab', label: 'Desk Tablet', l: 79, t: 69, w: 10, h: 6, tagTop: true },
      { id: 'speaker', label: 'Speaker', l: 48, t: 54, w: 5, h: 8, tagTop: true },
    ],
    itemsPort: [
      { id: 'pc', label: 'Cyan CRT', l: 57, t: 39, w: 25, h: 13, tagTop: true },
      { id: 'phones', label: 'Headphones', l: 45, t: 42, w: 10, h: 8, tagTop: true },
      { id: 'orb', label: 'Amber Orb', l: 84, t: 46, w: 13, h: 8, tagTop: true },
      { id: 'tab', label: 'Drawing Tab', l: 33, t: 49, w: 17, h: 5 },
      { id: 'phone', label: 'Phone', l: 81, t: 56, w: 11, h: 4 },
    ],
  },
  {
    id: 'devdesk',
    label: 'Night Dev Desk',
    land: '/room-themes/devdesk-land.webp',
    port: '/room-themes/devdesk-port.webp',
    itemsLand: [
      { id: 'pc', label: 'Ultrawide', l: 39, t: 51, w: 24, h: 19, tagTop: true },
      { id: 'code', label: 'Code Monitor', l: 22, t: 42, w: 13, h: 26, tagTop: true },
      { id: 'tab', label: 'Side Tablet', l: 66, t: 62, w: 13, h: 12, tagTop: true },
      { id: 'bulb', label: 'Edison Bulb', l: 88, t: 19, w: 6, h: 11 },
      { id: 'crt', label: 'Mini TV', l: 7, t: 56, w: 11, h: 14, tagTop: true },
    ],
    itemsPort: [
      { id: 'pc', label: 'Ultrawide', l: 34, t: 50, w: 34, h: 11, tagTop: true },
      { id: 'code', label: 'Code Monitor', l: 16, t: 47, w: 15, h: 16 },
      { id: 'tab', label: 'Side Tablet', l: 72, t: 59, w: 16, h: 6 },
      { id: 'bulb', label: 'Edison Bulb', l: 67, t: 25, w: 8, h: 7, tagTop: true },
    ],
  },
];

export function roomThemeById(id: RoomThemePref): RoomThemeDef {
  return ROOM_THEMES.find((r) => r.id === id) ?? ROOM_THEMES[0]!;
}
