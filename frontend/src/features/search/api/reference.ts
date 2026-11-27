import { useQuery } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { useTranslation } from 'react-i18next';
import type { components } from '../../../shared/api/schema';
import { COMMUNES, SPECIALTIES, WILAYAS, langOf, matchSpecialties } from '../lib/referenceData';

type Wilaya = components['schemas']['Wilaya'];
type Commune = components['schemas']['Commune'];
type Specialty = components['schemas']['Specialty'];
type SpokenLanguage = components['schemas']['SpokenLanguage'];
type Term = components['schemas']['TermSuggestion'];
type SupportContact = components['schemas']['SupportContact'];

export type { Wilaya, Commune, Specialty, SpokenLanguage, Term, SupportContact };

/**
 * 69 wilayas ordered by code (01 to 69).
 * Labels follow the Accept-Language header; changing language triggers a refetch.
 */
export function useWilayas() {
  const { i18n } = useTranslation('shared');
  const language = i18n.resolvedLanguage ?? i18n.language ?? 'en';

  return useQuery({
    queryKey: ['reference', 'wilayas', language],
    staleTime: 3_600_000,
    queryFn: async (): Promise<Wilaya[]> => {
      const { data, response } = await api.GET('/api/v1/reference/wilayas', {});
      if (response.ok && data?.items) {
        return data.items;
      }
      // Fallback for offline demo
      const lang = langOf(language);
      return WILAYAS.map((w) => ({
        code: w.code,
        label: w.label[lang],
        centre: w.centre,
      }));
    },
  });
}

/**
 * Communes for a wilaya. Server answers 200 with [] for wilayas without communes.
 * 404 NOT_FOUND is thrown if the wilaya code is invalid.
 */
export function useCommunes(wilayaCode: string | undefined) {
  const { i18n } = useTranslation('shared');
  const language = i18n.resolvedLanguage ?? i18n.language ?? 'en';

  return useQuery({
    queryKey: ['reference', 'communes', wilayaCode, language],
    enabled: !!wilayaCode,
    staleTime: 3_600_000,
    queryFn: async (): Promise<Commune[]> => {
      const { data, response } = await api.GET('/api/v1/reference/wilayas/{wilayaCode}/communes', {
        params: { path: { wilayaCode: wilayaCode! } },
      });
      if (response.ok && data?.items) {
        return data.items;
      }
      if (response.status === 404) {
        throw new Error('WILAYA_NOT_FOUND');
      }
      const lang = langOf(language);
      const local = COMMUNES[wilayaCode!] ?? [];
      return local.map((c) => ({
        code: c.code,
        wilayaCode: c.wilayaCode,
        label: c.label[lang],
        centre: null,
      }));
    },
  });
}

/**
 * All active specialties in the platform, ordered alphabetically by label in the request's language.
 */
export function useSpecialties() {
  const { i18n } = useTranslation('shared');
  const language = i18n.resolvedLanguage ?? i18n.language ?? 'en';

  return useQuery({
    queryKey: ['reference', 'specialties', language],
    staleTime: 3_600_000,
    queryFn: async (): Promise<Specialty[]> => {
      const { data, response } = await api.GET('/api/v1/reference/specialties', {});
      if (response.ok && data?.items) {
        return data.items;
      }
      const lang = langOf(language);
      return SPECIALTIES.map((s) => ({
        code: s.code,
        label: s.label[lang],
      }));
    },
  });
}

/**
 * Spoken languages for filtering doctors, ordered by label in the request's language.
 */
export function useSpokenLanguages() {
  const { i18n } = useTranslation('shared');
  const language = i18n.resolvedLanguage ?? i18n.language ?? 'en';

  return useQuery({
    queryKey: ['reference', 'languages', language],
    staleTime: 3_600_000,
    queryFn: async (): Promise<SpokenLanguage[]> => {
      const { data, response } = await api.GET('/api/v1/reference/languages', {});
      if (response.ok && data?.items) {
        return data.items;
      }
      return [];
    },
  });
}

/**
 * Autocomplete for specialties and services.
 * Must only be called with at least 2 characters (trimmed) and at most 60 characters.
 */
export function useSuggestions(q: string) {
  const { i18n } = useTranslation('shared');
  const language = i18n.resolvedLanguage ?? i18n.language ?? 'en';
  const term = q.trim().slice(0, 60);

  return useQuery({
    queryKey: ['reference', 'suggestions', term, language],
    staleTime: 60_000,
    enabled: term.length >= 2,
    queryFn: async (): Promise<Term[]> => {
      if (term.length < 2) return [];
      const { data, response } = await api.GET('/api/v1/reference/suggestions', {
        params: { query: { q: term } },
      });
      if (response.ok && data?.items) {
        return data.items;
      }
      const lang = langOf(language);
      return matchSpecialties(term, lang);
    },
  });
}

/**
 * Platform support contact email.
 */
export function useSupportContact() {
  return useQuery({
    queryKey: ['reference', 'support-contact'],
    staleTime: 3_600_000,
    queryFn: async (): Promise<SupportContact> => {
      const { data, response } = await api.GET('/api/v1/reference/support-contact', {});
      if (response.ok && data) {
        return data;
      }
      return { supportEmail: 'support@sehatii.dz' };
    },
  });
}
