/**
 * The page to open after a login, from the `returnTo` query parameter.
 *
 * Only a path inside the app is followed: a value that starts with a single "/". Anything else gives null, so the
 * caller falls back to the role's start page. That refuses absolute URLs ("https://..."), protocol-relative ones
 * ("//host") and "/\host", which browsers read as "//host".
 */
export function safeReturnTo(value: string | null | undefined): string | null {
  if (!value || !value.startsWith('/')) return null;
  if (value.startsWith('//') || value.startsWith('/\\')) return null;
  return value;
}
