import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';

export type PracticeProfile = components['schemas']['PracticeProfile'];
export type PracticeProfileUpdate = components['schemas']['PracticeProfileUpdate'];

const PROFILE_KEY = ['practice', 'profile'] as const;

/** EP-060: my practice profile, with the locked fields and the server-computed preview card (RV-03). */
export function usePracticeProfile() {
  return useQuery({ queryKey: PROFILE_KEY, queryFn: async () => unwrap(await api.GET('/api/v1/practice/profile')) });
}

function useStore() {
  const qc = useQueryClient();
  return (p: PracticeProfile) => {
    qc.setQueryData(PROFILE_KEY, p);
    void qc.invalidateQueries({ queryKey: ['practice', 'setup-status'] });
  };
}

/** EP-061: bio, spoken languages, public contact number and coverage label. Live at once. */
export function useUpdateProfile() {
  const store = useStore();
  return useMutation({
    mutationFn: async (body: PracticeProfileUpdate) => unwrap(await api.PUT('/api/v1/practice/profile', { body })),
    onSuccess: store,
  });
}

/** EP-062: the photo saves at once (multipart); jpg, png or webp up to 2 MB, checked by content. */
export function useUploadPhoto() {
  const store = useStore();
  return useMutation({
    mutationFn: async (photo: File) =>
      unwrap(
        await api.PUT('/api/v1/practice/profile/photo', {
          body: { photo: photo as unknown as string },
          bodySerializer: (body) => {
            const form = new FormData();
            form.append('photo', body.photo as unknown as Blob);
            return form;
          },
        }),
      ),
    onSuccess: store,
  });
}

/** EP-063: the card shows the placeholder afterwards. */
export function useRemovePhoto() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      const r = await api.DELETE('/api/v1/practice/profile/photo');
      if (!r.response.ok) unwrap(r);
    },
    onSuccess: () => {
      qc.setQueryData<PracticeProfile>(PROFILE_KEY, (old) =>
        old ? { ...old, photoUrl: null, preview: old.preview ? { ...old.preview, photoUrl: null } : null } : old,
      );
    },
  });
}
