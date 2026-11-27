import { useState } from 'react';

/** Reads #t=... once, hides it from the address bar, and keeps it in this tab's history entry. */
export function useFragmentToken(path: string): string | null {
  const [token] = useState<string | null>(() => {
    const fromHash = new URLSearchParams(window.location.hash.slice(1)).get('t');
    if (fromHash) {
      window.history.replaceState({ ...(window.history.state ?? {}), t: fromHash }, '', path);
      return fromHash;
    }
    return (window.history.state?.t as string | undefined) ?? null;
  });
  return token;
}
