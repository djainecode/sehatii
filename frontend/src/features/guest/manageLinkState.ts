export interface ManageLinkState {
  t: string;
  intent?: 'cancel' | 'reschedule';
  challengeId?: string;
}

/** Reads #t=...&intent=... once, hides it from the address bar, and keeps it in this tab's history entry. */
export function readManageLink(): ManageLinkState | null {
  const params = new URLSearchParams(window.location.hash.slice(1));
  const t = params.get('t');
  if (t) {
    const raw = params.get('intent');
    const intent = raw === 'cancel' || raw === 'reschedule' ? raw : undefined;
    // a new link: forget any challenge kept from an older one
    window.history.replaceState({ ...(window.history.state ?? {}), t, intent, challengeId: undefined }, '', '/m');
    return { t, intent };
  }
  const kept = window.history.state ?? {};
  return typeof kept.t === 'string' ? { t: kept.t, intent: kept.intent, challengeId: kept.challengeId } : null;
}

/** Keeps the challengeId next to the token, so a reload can show the code field again. */
export function rememberChallenge(challengeId: string): void {
  window.history.replaceState({ ...(window.history.state ?? {}), challengeId }, '');
}
