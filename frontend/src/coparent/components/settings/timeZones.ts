/**
 * Time zones for the family settings picker. The list comes from the browser itself where it can
 * say (`Intl.supportedValuesOf`), so it never drifts from the IANA database the server validates
 * against (`ZoneId.of`); an older engine gets the short list onboarding offers instead.
 */

/** The zones onboarding offers, and what an empty search suggests first. */
export const COMMON_TIME_ZONES = [
  'Europe/London',
  'Europe/Dublin',
  'Europe/Paris',
  'Europe/Berlin',
  'Europe/Madrid',
  'Europe/Rome',
  'Europe/Lisbon',
  'America/New_York',
  'America/Chicago',
  'America/Denver',
  'America/Los_Angeles',
  'America/Vancouver',
  'America/Toronto',
  'America/Mexico_City',
  'America/Sao_Paulo',
  'Africa/Johannesburg',
  'Asia/Dubai',
  'Asia/Kolkata',
  'Asia/Singapore',
  'Asia/Hong_Kong',
  'Asia/Tokyo',
  'Australia/Sydney',
  'Pacific/Auckland',
];

type IntlWithZones = typeof Intl & { supportedValuesOf?: (key: 'timeZone') => string[] };

let cachedZones: string[] | null = null;

/** Every zone the browser knows, plus UTC (some engines leave it out of the list). */
export function allTimeZones(): string[] {
  if (cachedZones) return cachedZones;
  let zones: string[] = [];
  try {
    zones = (Intl as IntlWithZones).supportedValuesOf?.('timeZone') ?? [];
  } catch {
    zones = [];
  }
  if (zones.length === 0) zones = [...COMMON_TIME_ZONES];
  cachedZones = zones.includes('UTC') ? zones : [...zones, 'UTC'];
  return cachedZones;
}

/** "America/New_York" reads as "New York"; the city is how people recognise a zone. */
export function zoneCity(zone: string): string {
  const last = zone.split('/').pop() || zone;
  return last.replace(/_/g, ' ');
}

/** The zone id with spaces for underscores, as shown beside the city. */
export function zoneId(zone: string): string {
  return zone.replace(/_/g, ' ');
}

const offsets = new Map<string, string | null>();

/**
 * The zone's offset right now, such as "GMT+1", or null where the engine cannot say. Cached per
 * zone for the page's life: an offset only changes at a daylight-saving boundary.
 */
export function zoneOffset(zone: string): string | null {
  if (offsets.has(zone)) return offsets.get(zone) ?? null;
  let offset: string | null = null;
  try {
    // 'shortOffset' is newer than this project's TypeScript lib; an engine without it throws a
    // RangeError, which leaves the offset unknown rather than breaking the picker.
    const options = { timeZone: zone, timeZoneName: 'shortOffset' } as unknown as Intl.DateTimeFormatOptions;
    offset =
      new Intl.DateTimeFormat('en-GB', options)
        .formatToParts(new Date())
        .find((part) => part.type === 'timeZoneName')?.value ?? null;
  } catch {
    offset = null;
  }
  offsets.set(zone, offset);
  return offset;
}

const normalise = (text: string) => text.trim().toLowerCase().replace(/_/g, ' ').replace(/\s+/g, ' ');

/** Zones whose id or city contains the search, cities that start with it first. */
export function searchTimeZones(zones: string[], query: string): string[] {
  const wanted = normalise(query);
  if (!wanted) return COMMON_TIME_ZONES.filter((zone) => zones.includes(zone));
  const starts: string[] = [];
  const contains: string[] = [];
  for (const zone of zones) {
    const city = normalise(zoneCity(zone));
    if (city.startsWith(wanted)) starts.push(zone);
    else if (normalise(zone).includes(wanted)) contains.push(zone);
  }
  return [...starts, ...contains];
}

/** "London · Europe/London · GMT" */
export function describeZone(zone: string): string {
  const offset = zoneOffset(zone);
  return [zoneCity(zone), zoneId(zone), offset].filter(Boolean).join(' · ');
}
