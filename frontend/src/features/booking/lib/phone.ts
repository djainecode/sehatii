/** Client-side shape check only; the server decides (BR-03): 05/06/07 + 8 digits, or +213 / 00213 forms. */
export function looksLikeAlgerianMobile(raw: string): boolean {
  const v = raw.replace(/[\s.\-()]/g, '');
  return /^0[567]\d{8}$/.test(v) || /^(\+213|00213)[567]\d{8}$/.test(v);
}

/** "0661 23 45 67" or "+213661234567" becomes "06******67": the first two and last two digits only. */
export function maskPhone(raw: string): string {
  let d = raw.replace(/\D/g, '');
  if (d.startsWith('00213')) d = '0' + d.slice(5);
  else if (d.startsWith('213')) d = '0' + d.slice(3);
  if (d.length < 5) return raw;
  return d.slice(0, 2) + '*'.repeat(d.length - 4) + d.slice(-2);
}
