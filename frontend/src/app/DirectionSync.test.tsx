import { describe, it, expect } from 'vitest';
import { render } from '@testing-library/react';
import { DirectionProvider, MantineProvider } from '@mantine/core';
import { DirectionSync } from './DirectionSync';
import i18n from '../shared/i18n/i18n';

describe('DirectionSync (RTL Sync)', () => {
  it('updates document.documentElement.dir to rtl when Arabic is selected', async () => {
    await i18n.changeLanguage('ar');

    render(
      <DirectionProvider>
        <MantineProvider>
          <DirectionSync />
        </MantineProvider>
      </DirectionProvider>
    );

    expect(document.documentElement.dir).toBe('rtl');
    expect(document.documentElement.lang).toBe('ar');
  });

  it('updates document.documentElement.dir to ltr when English is selected', async () => {
    await i18n.changeLanguage('en');

    render(
      <DirectionProvider>
        <MantineProvider>
          <DirectionSync />
        </MantineProvider>
      </DirectionProvider>
    );

    expect(document.documentElement.dir).toBe('ltr');
    expect(document.documentElement.lang).toBe('en');
  });
});
