import '@mantine/core/styles.css';
import '@mantine/notifications/styles.css';
import '@mantine/dates/styles.css';
import { DirectionProvider, MantineProvider } from '@mantine/core';
import { Notifications } from '@mantine/notifications';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { theme } from './theme';
import { DirectionSync } from './DirectionSync';
import { AuthInitializer } from './AuthInitializer';
import { AppRouter } from './router';
import '../shared/i18n/i18n';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      staleTime: 30_000,
    },
  },
});

export function App() {
  return (
    <DirectionProvider>
      <MantineProvider theme={theme}>
        <DirectionSync />
        <Notifications position="top-right" />
        <QueryClientProvider client={queryClient}>
          <AuthInitializer>
            <AppRouter />
          </AuthInitializer>
        </QueryClientProvider>
      </MantineProvider>
    </DirectionProvider>
  );
}
