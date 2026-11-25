import type { ReactNode } from 'react';
import classes from './DirIcon.module.css';

/** Wraps a directional icon (arrow, chevron) so it flips in right-to-left. Non-directional icons must not use it. */
export function DirIcon({ children }: { children: ReactNode }) {
  return <span className={classes.flip}>{children}</span>;
}
