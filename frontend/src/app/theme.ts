import { createTheme, rem, type CSSVariablesResolver } from '@mantine/core';

/** The only place where colours and sizes are chosen. */
export const theme = createTheme({
  primaryColor: 'teal',
  primaryShade: { light: 7, dark: 5 },
  defaultRadius: 'md',
  fontFamily: "Inter, 'Noto Sans Arabic', system-ui, sans-serif",
  headings: { fontFamily: "Inter, 'Noto Sans Arabic', system-ui, sans-serif", fontWeight: '600' },
  breakpoints: { xs: '36em', sm: '48em', md: '62em', lg: '75em', xl: '88em' },
  other: { touchTarget: rem(44), phoneMax: rem(720), narrowColumn: rem(480), formColumn: rem(560) },
});

export const cssVariablesResolver: CSSVariablesResolver = (t) => ({
  variables: {
    '--touch-target': t.other.touchTarget as string,
    '--phone-max': t.other.phoneMax as string,
    '--narrow-column': t.other.narrowColumn as string,
    '--form-column': t.other.formColumn as string,
  },
  light: {},
  dark: {},
});
