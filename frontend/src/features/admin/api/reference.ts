import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';

export type ReferenceKind = components['schemas']['ReferenceKind'];
export type ReferenceEntry = components['schemas']['ReferenceEntry'];
export type ReferenceEntryCreate = components['schemas']['ReferenceEntryCreate'];
export type ReferenceEntryUpdate = components['schemas']['ReferenceEntryUpdate'];
export type ImportReport = components['schemas']['ImportReport'];
export type PlatformSetting = components['schemas']['PlatformSetting'];
export type PlatformSettingUpdate = components['schemas']['PlatformSettingUpdate'];
export type SettingKey = components['schemas']['SettingKey'];

const refKey = (kind: ReferenceKind) => ['admin', 'reference', kind] as const;

/** EP-036: every entry of a kind, inactive ones included; communes of a wilaya and services of a specialty by parentCode. */
export function useReferenceEntries(kind: ReferenceKind, parentCode?: string | null, enabled = true) {
  return useQuery({
    queryKey: [...refKey(kind), parentCode ?? null],
    enabled,
    queryFn: async () =>
      unwrap(await api.GET('/api/v1/admin/reference/{kind}', { params: { path: { kind }, query: { parentCode: parentCode ?? undefined } } })),
  });
}

function useRefreshKind(kind: ReferenceKind) {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: refKey(kind) });
    // The public pickers read the same lists.
    void qc.invalidateQueries({ queryKey: ['reference'] });
  };
}

/** EP-037: the code is fixed once created (CODE_TAKEN on the code field). */
export function useCreateReferenceEntry(kind: ReferenceKind) {
  const refresh = useRefreshKind(kind);
  return useMutation({
    mutationFn: async (body: ReferenceEntryCreate) => unwrap(await api.POST('/api/v1/admin/reference/{kind}', { params: { path: { kind } }, body })),
    onSuccess: refresh,
  });
}

/** EP-038: labels, synonyms and the centre point. */
export function useUpdateReferenceEntry(kind: ReferenceKind) {
  const refresh = useRefreshKind(kind);
  return useMutation({
    mutationFn: async ({ code, body }: { code: string; body: ReferenceEntryUpdate }) =>
      unwrap(await api.PUT('/api/v1/admin/reference/{kind}/{code}', { params: { path: { kind, code } }, body })),
    onSuccess: refresh,
  });
}

/** EP-039 / EP-040: never removed, only switched off and on (FR-REF-03). */
export function useSetReferenceActive(kind: ReferenceKind) {
  const refresh = useRefreshKind(kind);
  return useMutation({
    mutationFn: async ({ code, active }: { code: string; active: boolean }) =>
      unwrap(
        active
          ? await api.POST('/api/v1/admin/reference/{kind}/{code}/reactivate', { params: { path: { kind, code } } })
          : await api.POST('/api/v1/admin/reference/{kind}/{code}/deactivate', { params: { path: { kind, code } } }),
      ),
    onSuccess: refresh,
  });
}

/** EP-041: rows are added or updated by code; rejected rows come back in the report. */
export function useImportReferenceCsv(kind: ReferenceKind) {
  const refresh = useRefreshKind(kind);
  return useMutation({
    mutationFn: async (file: File) =>
      unwrap(
        await api.POST('/api/v1/admin/reference/{kind}/import', {
          params: { path: { kind } },
          body: { file: file as unknown as string },
          bodySerializer: (body) => {
            const form = new FormData();
            form.append('file', body.file as unknown as Blob);
            return form;
          },
        }),
      ),
    onSuccess: refresh,
  });
}

/** EP-042: the header row of the kind, saved as a file. */
export async function downloadReferenceTemplate(kind: ReferenceKind) {
  const result = await api.GET('/api/v1/admin/reference/{kind}/import-template', { params: { path: { kind } }, parseAs: 'blob' });
  const blob = unwrap(result) as unknown as Blob;
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${kind}-template.csv`;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 0);
}

const SETTINGS_KEY = ['admin', 'settings'] as const;

/** EP-043: the defaults and limits, the lead time and the support email. */
export function usePlatformSettings() {
  return useQuery({ queryKey: SETTINGS_KEY, queryFn: async () => unwrap(await api.GET('/api/v1/admin/settings')) });
}

/** EP-044: one key at a time; removing a limit a doctor uses is SETTING_LIMIT_IN_USE. */
export function useUpdatePlatformSetting() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ key, body }: { key: SettingKey; body: PlatformSettingUpdate }) =>
      unwrap(await api.PUT('/api/v1/admin/settings/{key}', { params: { path: { key } }, body })),
    onSuccess: (s) => {
      qc.setQueryData<{ items: PlatformSetting[] }>(SETTINGS_KEY, (old) =>
        old ? { ...old, items: old.items.map((i) => (i.key === s.key ? s : i)) } : old,
      );
      void qc.invalidateQueries({ queryKey: ['reference'] });
    },
  });
}
