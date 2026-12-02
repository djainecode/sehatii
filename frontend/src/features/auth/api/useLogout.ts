import { useQueryClient } from '@tanstack/react-query';
import { api, setLoggedIn } from '../../../shared/api/client';
import { ME_KEY } from '../../../app/session';

export function useLogout() {
  const qc = useQueryClient();

  return async () => {
    try {
      await api.POST('/api/v1/auth/logout', {});
    } finally {
      setLoggedIn(false);
      qc.setQueryData(ME_KEY, null);
      // Nothing the previous account could read stays in the cache.
      qc.removeQueries({ predicate: (q) => q.queryKey[0] !== ME_KEY[0] });
      await qc.invalidateQueries({ queryKey: ME_KEY });
    }
  };
}
