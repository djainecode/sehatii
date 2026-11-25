import type { ReactNode } from 'react';

/** A left-to-right run inside any text: times, dates, phone numbers, prices, emails. */
export function Ltr({ children }: { children: ReactNode }) {
  return <bdi dir="ltr">{children}</bdi>;
}

/** A name of mixed script. */
export function Name({ children }: { children: ReactNode }) {
  return <bdi>{children}</bdi>;
}
