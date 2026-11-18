import { useMutation } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { useAuthStore } from '../../../app/authStore';
import type { ApiError } from '../../../shared/ui/FormErrorFieldSet/FormErrorFieldSet';

interface LoginInput {
  login: string;
  password: string;
}

export function useLogin() {
  const setAccount = useAuthStore((s) => s.setAccount);

  return useMutation({
    mutationFn: async (data: LoginInput) => {
      const { data: body, error, response } = await api.POST('/api/v1/auth/login', {
        body: data,
      });
      if (!response.ok || error) {
        const err = error as ApiError | undefined;
        throw err ?? { code: 'INTERNAL_ERROR' };
      }
      return body!;
    },
    onSuccess: (data) => {
      if (data.authenticated && data.account) {
        setAccount(data.account as Parameters<typeof setAccount>[0]);
      }
    },
  });
}
