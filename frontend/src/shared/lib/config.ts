/** Configuration lives here, never in components. */
export const MAP_TILE_URL: string =
  import.meta.env.VITE_MAP_TILE_URL ?? 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
export const MAP_ATTRIBUTION: string = import.meta.env.VITE_MAP_ATTRIBUTION ?? '© OpenStreetMap contributors';
/** Where the map opens when nothing is known (centre of Algeria). */
export const ALGERIA_CENTRE: [number, number] = [28.0339, 1.6596];
/** The longest booking horizon, in days (today plus 4 weeks). */
export const MAX_HORIZON_DAYS = 28;
/** Page size of lists (CMP-08). */
export const PAGE_SIZE = 10;
/** External map link for an address (opens the map app). */
export const mapsLink = (lat: number, lng: number) => `https://www.google.com/maps/search/?api=1&query=${lat},${lng}`;
