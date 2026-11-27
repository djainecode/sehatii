/// <reference types="vitest" />
import { defineConfig, type ProxyOptions } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

// API_TARGET picks where /api calls go:
//   "mock"  (default) every call to Prism on 4010
//   "mixed" what the real backend has (REAL_PATHS) to it on 8080, everything else to Prism
//   "real"  every call to the backend on 8080
const apiTarget = process.env.API_TARGET ?? 'mock';
const useMock = apiTarget === 'mock';

// The calls the real backend answers today. A key that starts with ^ is a regular expression on the path.
const REAL_PATHS = [
  '^/api/v1/auth/(csrf|login|refresh|logout|registration/start|registration/verify)(\\?.*)?$',
  '^/api/v1/me(\\?.*)?$',
  '^/api/v1/links/verify-email(\\?.*)?$',
  '^/api/v1/guest/otp/(start|verify)(\\?.*)?$',
  '^/api/v1/dev/sms-messages(\\?.*)?$',
  '^/api/v1/reference/(wilayas|wilayas/[^/?]+/communes|specialties|languages|suggestions|support-contact)(\\?.*)?$',
];

// The real backend: no changes to the request, so it sees the same address as the browser.
const toReal: ProxyOptions = { target: 'http://localhost:8080', changeOrigin: false };

// Prism: it only checks that the session cookies exist, so send dummy ones. MOCK_ROLE and MOCK_PREFER are the
// review's fix 3 (they act on the calls that go to the mock).
const toMock: ProxyOptions = {
  target: 'http://localhost:4010',
  changeOrigin: true,
  configure: (proxy) => {
    proxy.on('proxyReq', (proxyReq, req) => {
      const dummy = 'SEHATII_AT=mock; SEHATII_RT=mock; SEHATII_GS=mock';
      const existing = proxyReq.getHeader('cookie');
      proxyReq.setHeader('cookie', existing ? `${existing}; ${dummy}` : dummy);

      const path = (req.url ?? '').split('?')[0];

      // Dev only: pretend to be logged in as a role (MOCK_ROLE=patient|doctor|admin).
      const role = process.env.MOCK_ROLE;
      if (role && req.method === 'GET' && path === '/api/v1/me') {
        proxyReq.setHeader('Prefer', `example=${role}`);
      }

      // Dev only: force one example on one endpoint, e.g.
      // MOCK_PREFER_PATH=/api/v1/guest/manage/start  MOCK_PREFER="code=429, example=OTP_RESEND_TOO_SOON"
      const preferPath = process.env.MOCK_PREFER_PATH;
      const prefer = process.env.MOCK_PREFER;
      if (preferPath && prefer && path === preferPath) {
        proxyReq.setHeader('Prefer', prefer);
      }
    });
  },
};

function proxyTable(): Record<string, ProxyOptions> {
  if (apiTarget === 'real') return { '/api': toReal };
  if (apiTarget === 'mixed') {
    const table: Record<string, ProxyOptions> = {};
    for (const path of REAL_PATHS) table[path] = toReal; // checked first, in this order
    table['/api'] = toMock; // everything else
    return table;
  }
  return { '/api': toMock };
}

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
  // The CSRF fallback value in the API client is for the mock only.
  define: { __USE_MOCK__: JSON.stringify(useMock) },
  server: { port: 5173, strictPort: true, proxy: proxyTable() },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
  },
});
