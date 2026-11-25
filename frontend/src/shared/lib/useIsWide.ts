import { useMediaQuery } from '@mantine/hooks';

/** Wide layout starts at 992 px (Mantine md). Below it, the phone layout. */
export function useIsWide(): boolean {
  return useMediaQuery('(min-width: 62em)', false, { getInitialValueInEffect: false }) ?? false;
}
