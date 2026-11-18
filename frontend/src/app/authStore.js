import { create } from 'zustand';
import { setLoggedIn, setOnSessionExpired } from '../shared/api/client';
export const useAuthStore = create((set) => {
    // Register the session-expired callback with the API client
    setOnSessionExpired(() => set({ sessionExpired: true }));
    return {
        account: null,
        sessionExpired: false,
        setAccount: (account) => {
            setLoggedIn(account !== null);
            set({ account, sessionExpired: false });
        },
        setSessionExpired: (val) => set({ sessionExpired: val }),
        logout: () => {
            setLoggedIn(false);
            set({ account: null, sessionExpired: false });
        },
    };
});
