
/// <reference types="vitest" />

import { defineConfig } from 'vitest/config';
import type { ProxyOptions } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

const apiTarget = process.env.API_TARGET ?? 'mock';
const useMock = apiTarget === 'mock';

const REAL_PATHS = [
  '^/api/v1/auth/(csrf|login|refresh|logout|registration/start|registration/verify)(\\?.*)?$',
  '^/api/v1/me(\\?.*)?$',
  '^/api/v1/links/verify-email(\\?.*)?$',
  '^/api/v1/guest/otp/(start|verify)(\\?.*)?$',
  '^/api/v1/dev/sms-messages(\\?.*)?$',
  '^/api/v1/reference/(wilayas|wilayas/[^/?]+/communes|specialties|languages|suggestions|support-contact)(\\?.*)?$',
  '^/api/v1/search/doctors(\\?.*)?$',
  '^/api/v1/doctors/[^/?]+(\\?.*)?$',
  '^/api/v1/doctors/[^/?]+/(slots|availability)(\\?.*)?$',
  '^/api/v1/patient/appointments(/[0-9]+)?(\\?.*)?$',
  '^/api/v1/guest/appointments(/[0-9]+)?(\\?.*)?$',
  '^/api/v1/guest/manage/(start|verify)(\\?.*)?$',
  '^/api/v1/practice/agenda(\\?.*)?$',
  '^/api/v1/practice/appointments/[0-9]+(\\?.*)?$',
  // Slice 4: profile (not the photo), setup status, policies (read only), offerings, services (not the notice dismissal) and types.
  '^/api/v1/practice/(profile|setup-status|policies|services|offerings|consultation-types)(\\?.*)?$',
  '^/api/v1/practice/(offerings|consultation-types)/[0-9]+(/(deactivate|reactivate))?(\\?.*)?$',
  // Slice 8: cancel, reschedule and the doctor's marks.
  '^/api/v1/(patient|guest)/appointments/[0-9]+/(cancel|reschedule|reschedule-slots|reschedule-availability)(\\?.*)?$',
  '^/api/v1/practice/appointments/[0-9]+/cancel(\\?.*)?$',
  '^/api/v1/practice/appointments/[0-9]+/(mark-attended|mark-no-show)(\\?.*)?$',
  // Slice 9: the bell and attendance.
  '^/api/v1/me/notifications(/unread-count|/read-all|/[0-9]+/read)?(\\?.*)?$',
  '^/api/v1/links/(confirm-attendance|attendance/inspect)(\\?.*)?$',
  '^/api/v1/(patient|guest)/appointments/[0-9]+/confirm-attendance(\\?.*)?$',
  // Slice 3: the application, and the admin's queue, detail and document (approve and reject stay on the mock).
  '^/api/v1/applications(\\?.*)?$',
  '^/api/v1/admin/applications(/[0-9]+(/documents/[0-9]+)?)?(\\?.*)?$',
  // Slice 5: the schedule's windows and days off (the window move stays on the mock).
  '^/api/v1/practice/windows(/[0-9]+(/deactivate)?)?(\\?.*)?$',
  '^/api/v1/practice/days-off(/[0-9]+)?(\\?.*)?$',
  // Slice 1: the first password from a setup link.
  '^/api/v1/links/set-password(\\?.*)?$',
];

const toReal: ProxyOptions = {
  target: 'http://127.0.0.1:8080',
  changeOrigin: false,
};

const toMock: ProxyOptions = {
  target: 'http://localhost:4010',
  changeOrigin: true,
  configure: (proxy) => {
    proxy.on('proxyReq', (proxyReq, req) => {
      const dummy = 'SEHATII_AT=mock; SEHATII_RT=mock; SEHATII_GS=mock';
      const existing = proxyReq.getHeader('cookie');

      proxyReq.setHeader(
        'cookie',
        existing ? `${existing}; ${dummy}` : dummy,
      );

      const path = (req.url ?? '').split('?')[0];
      const role = process.env.MOCK_ROLE;

      if (role && req.method === 'GET' && path === '/api/v1/me') {
        proxyReq.setHeader('Prefer', `example=${role}`);
      }

      const preferPath = process.env.MOCK_PREFER_PATH;
      const prefer = process.env.MOCK_PREFER;

      if (preferPath && prefer && path === preferPath) {
        proxyReq.setHeader('Prefer', prefer);
      }
    });
  },
};

function proxyTable(): Record<string, ProxyOptions> {
  if (apiTarget === 'real') {
    return { '/api': toReal };
  }

  if (apiTarget === 'mixed') {
    const table: Record<string, ProxyOptions> = {};

    for (const path of REAL_PATHS) {
      table[path] = toReal;
    }

    table['/api'] = toMock;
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
  define: {
    __USE_MOCK__: JSON.stringify(useMock),
  },
  server: {
    port: 5173,
    strictPort: true,
    proxy: proxyTable(),
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
  },
});
