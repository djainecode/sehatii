/** Client-side shape check: 05/06/07 + 8 digits, or +213 / 00213 forms. */
export function isAlgerianMobile(input: string): boolean {
  const digits = input.replace(/[\s.\-()]/g, '');
  return /^0[567]\d{8}$/.test(digits) || /^(\+213|00213)[567]\d{8}$/.test(digits);
}
