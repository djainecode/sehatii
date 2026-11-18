import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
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
    return (_jsx(DirectionProvider, { children: _jsxs(MantineProvider, { theme: theme, children: [_jsx(DirectionSync, {}), _jsx(Notifications, { position: "top-right" }), _jsx(QueryClientProvider, { client: queryClient, children: _jsx(AuthInitializer, { children: _jsx(AppRouter, {}) }) })] }) }));
}
