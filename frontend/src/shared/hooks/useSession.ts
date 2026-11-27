import { useAuthStore } from '../../app/authStore';

/** The signed-in account for the patient screens, read from the lead's auth store (filled once at startup by AuthInitializer). */
export function useSession() {
  const account = useAuthStore((s) => s.account);
  return { loading: false, account, refetch: () => {} };
}
