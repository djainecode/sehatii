import { useRef } from 'react';

/** A client UUID generated once per attempt and reused on retries; call `renew()` to start a new attempt. */
export function useIdempotencyKey() {
  const ref = useRef<string>(crypto.randomUUID());
  return { get: () => ref.current, renew: () => (ref.current = crypto.randomUUID()) };
}
