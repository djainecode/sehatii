/// <reference types="vitest" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

const useMock = (process.env.API_TARGET ?? 'mock') === 'mock';

export default defineConfig({
  plugins: [
    react(),
    VitePWA({
      registerType: 'autoUpdate',
      includeAssets: ['favicon.svg', 'icons.svg'],
      manifest: {
        name: 'Sehatii - صحتي',
        short_name: 'Sehatii',
        description: 'Online medical consultation booking in Algeria',
        theme_color: '#12b886',
        background_color: '#ffffff',
        display: 'standalone',
        start_url: '/',
        icons: [
          {
            src: '/favicon.svg',
            sizes: '192x192 512x512',
            type: 'image/svg+xml',
            purpose: 'any maskable',
          },
        ],
      },
    }),
  ],
  define: { __USE_MOCK__: JSON.stringify(useMock) },
  server: {
    proxy: {
      '/api': {
        target: useMock ? 'http://localhost:4010' : 'http://localhost:8080',
        changeOrigin: true,
        configure: (proxy) => {
          if (!useMock) return;
          // The mock only checks that the session cookies exist, so send dummy ones.
          proxy.on('proxyReq', (proxyReq) => {
            const dummy = 'SEHATII_AT=mock; SEHATII_RT=mock; SEHATII_GS=mock';
            const existing = proxyReq.getHeader('cookie');
            proxyReq.setHeader('cookie', existing ? `${existing}; ${dummy}` : dummy);
          });
        },
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
  },
});
