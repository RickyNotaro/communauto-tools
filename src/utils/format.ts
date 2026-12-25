export function formatDistance(meters: number): string {
  return meters < 1000 ? `${Math.round(meters)} m` : `${(meters / 1000).toLocaleString('fr-CA', { maximumFractionDigits: 1 })} km`;
}

export function formatDate(iso: string): string {
  return new Date(iso).toLocaleString('fr-CA', { dateStyle: 'medium', timeStyle: 'short' });
}

/** `LastUse` is a number of hours. */
export function formatLastUse(hours: number): string {
  if (hours < 1) return "il y a moins d'une heure";
  if (hours < 48) return `il y a ${hours} h`;
  return `il y a ${Math.floor(hours / 24)} jours`;
}

const COLORS: Record<string, string> = {
  silver: 'argent',
  white: 'blanc',
  grey: 'gris',
  gray: 'gris',
  black: 'noir',
  blue: 'bleu',
  'navy blue': 'bleu marine',
  red: 'rouge',
  green: 'vert',
  verdigris: 'vert-de-gris',
};

/** The API returns colors in English, whatever the requested language. */
export function formatColor(color: string): string {
  return COLORS[color.toLowerCase()] ?? color;
}

const ACCESSORIES: Record<number, string> = {
  4: 'Bluetooth',
  16: 'Régulateur de vitesse',
  64: 'Caméra de recul',
  1024: 'Sièges chauffants',
  16384: 'Volant chauffant',
  262144: 'Démarrage à distance',
  2097152: 'Apple CarPlay',
  33554432: 'Android Auto',
  67108864: 'Toit ouvrant',
  268435456: 'Sièges en cuir',
  1073741824: 'Aide au stationnement',
};

export function formatAccessories(codes: number[] | null): string {
  const known = (codes ?? []).map((c) => ACCESSORIES[c]).filter(Boolean);
  return known.length ? known.join(', ') : 'Aucun connu';
}
