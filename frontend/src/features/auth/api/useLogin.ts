import { useMutation, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { ME_KEY } from '../../../app/session';
import { toApiError, ApiError } from '../../../shared/api/errors';

export type { ApiError };

interface LoginInput {
  login: string;
  password: string;
}

export function useLogin() {
  const qc = useQueryClient();

  return useMutation({
    mutationFn: async (data: LoginInput) => {
      const { data: body, error, response } = await api.POST('/api/v1/auth/login', {
        body: data,
      });
      if (!response.ok || error) {
        throw toApiError(error, response);
      }
      return body!;
    },
    // GET /me again; mutateAsync resolves once the session has the new account.
    onSuccess: () => qc.invalidateQueries({ queryKey: ME_KEY }),
  });
}
