import { create } from 'zustand';
import { setLoggedIn, setOnSessionExpired } from '../shared/api/client';

export type Role = 'PATIENT' | 'DOCTOR' | 'ADMIN';

export interface Account {
  accountId: number;
  role: Role;
  firstName: string | null;
  familyName: string | null;
  email: string;
  emailVerified: boolean;
  language: string;
}

interface AuthState {
  account: Account | null;
  sessionExpired: boolean;
  setAccount: (account: Account | null) => void;
  setSessionExpired: (val: boolean) => void;
  logout: () => void;
}

export const useAuthStore = create<AuthState>((set) => {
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
