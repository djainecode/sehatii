import { useQuery } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import { acceptLanguage } from '../../../shared/api/lang';
import { useTranslation } from 'react-i18next';
import type { components } from '../../../shared/api/schema';
import { COMMUNES, SPECIALTIES, WILAYAS, langOf, matchSpecialties, normalize } from '../lib/referenceData';

const header = () => ({ 'Accept-Language': acceptLanguage() });
type Wilaya = components['schemas']['Wilaya'];
type Commune = components['schemas']['Commune'];
type Term = components['schemas']['TermSuggestion'];

/** Never lets a failed call hide the local data. */
async function attempt<T>(run: () => Promise<T[]>): Promise<{ items: T[]; failed: boolean }> {
  try {
    return { items: await run(), failed: false };
  } catch {
    return { items: [], failed: true };
  }
}

const sortBy = <T extends { label: string }>(items: T[], lang: string) => [...items].sort((a, b) => a.label.localeCompare(b.label, lang));

export function useWilayas() {
  const { i18n } = useTranslation('shared');
  return useQuery({
    queryKey: ['reference', 'wilayas', i18n.language],
    staleTime: 3_600_000,
    queryFn: async (): Promise<Wilaya[]> => {
      const lang = langOf(i18n.language);
      const server = await attempt(async () => unwrap(await api.GET('/api/v1/reference/wilayas', { params: { header: header() } })).items);
      const byCode = new Map<string, Wilaya>(server.items.map((w) => [w.code, w]));
      // The local labels translate the two demo wilayas; the server's own entries stay for every other code.
      for (const w of WILAYAS) byCode.set(w.code, { code: w.code, label: w.label[lang], centre: byCode.get(w.code)?.centre ?? w.centre });
      return sortBy([...byCode.values()], lang);
    },
  });
}

export function useCommunes(wilayaCode: string | undefined) {
  const { i18n } = useTranslation('shared');
  return useQuery({
    queryKey: ['reference', 'communes', wilayaCode, i18n.language],
    enabled: !!wilayaCode,
    staleTime: 3_600_000,
    queryFn: async (): Promise<Commune[]> => {
      const lang = langOf(i18n.language);
      const local = COMMUNES[wilayaCode!] ?? [];
      const server = await attempt(async () =>
        unwrap(await api.GET('/api/v1/reference/wilayas/{wilayaCode}/communes', { params: { path: { wilayaCode: wilayaCode! }, header: header() } })).items,
      );
      // Only communes of the asked wilaya (the mock answers with the same list for every wilaya).
      const byCode = new Map<string, Commune>(server.items.filter((c) => c.wilayaCode === wilayaCode && c.code.startsWith(wilayaCode!)).map((c) => [c.code, c]));
      for (const c of local) byCode.set(c.code, { code: c.code, wilayaCode: c.wilayaCode, label: c.label[lang], centre: byCode.get(c.code)?.centre ?? null });
      // Any other wilaya: only the server answered, so a failure there is a real error.
      if (local.length === 0 && server.failed) throw new Error('communes');
      return sortBy([...byCode.values()], lang);
    },
  });
}

export function useSpokenLanguages() {
  const { i18n } = useTranslation('shared');
  return useQuery({
    queryKey: ['reference', 'languages', i18n.language],
    staleTime: 3_600_000,
    queryFn: async () => unwrap(await api.GET('/api/v1/reference/languages', { params: { header: header() } })).items,
  });
}

/** Specialties and services typed into SHR-01: the server's suggestions plus Dentistry and General medicine, in the visitor's language. */
export function useSuggestions(q: string) {
  const { i18n } = useTranslation('shared');
  const term = q.trim();
  return useQuery({
    queryKey: ['reference', 'suggestions', term, i18n.language],
    staleTime: 60_000,
    queryFn: async (): Promise<Term[]> => {
      const lang = langOf(i18n.language);
      const local = matchSpecialties(term, lang);
      const server =
        term.length >= 2
          ? await attempt(async () => unwrap(await api.GET('/api/v1/reference/suggestions', { params: { query: { q: term }, header: header() } })).items)
          : { items: [] as Term[], failed: false };
      const known = new Map(SPECIALTIES.map((s) => [s.code, s.label[lang]]));
      // Server items keep their code; a known code takes the label in the visitor's language.
      const translated = server.items.map((t) => (known.has(t.code) ? { ...t, label: known.get(t.code)! } : t));
      const seen = new Set<string>();
      return [...translated, ...local].filter((t) => (seen.has(`${t.kind}:${t.code}`) ? false : (seen.add(`${t.kind}:${t.code}`), true)))
        .filter((t) => !term || normalize(t.label).includes(normalize(term)) || local.some((l) => l.code === t.code));
    },
  });
}
