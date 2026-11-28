import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

const useMock = (process.env.API_TARGET ?? 'mock') === 'mock';

export default defineConfig({
  plugins: [react()],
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
  test: { environment: 'jsdom', globals: true },
});
