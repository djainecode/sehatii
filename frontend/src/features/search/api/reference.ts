
import { useQuery } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import { useTranslation } from 'react-i18next';
import type { components } from '../../../shared/api/schema';

type Wilaya = components['schemas']['Wilaya'];
type Commune = components['schemas']['Commune'];
type Specialty = components['schemas']['Specialty'];
type SpokenLanguage = components['schemas']['SpokenLanguage'];
type Term = components['schemas']['TermSuggestion'];
type SupportContact = components['schemas']['SupportContact'];

export type {
  Wilaya,
  Commune,
  Specialty,
  SpokenLanguage,
  Term,
  SupportContact,
};

/**
 * 69 wilayas ordered by code (01 to 69) as returned by the server.
 * Labels follow the Accept-Language header; changing language triggers a refetch.
 */
export function useWilayas() {
  const { i18n } = useTranslation('shared');
  const language = i18n.resolvedLanguage ?? i18n.language ?? 'en';

  return useQuery({
    queryKey: ['reference', 'wilayas', language],
    staleTime: 3_600_000,
    queryFn: async (): Promise<Wilaya[]> => {
      const data = unwrap(
        await api.GET('/api/v1/reference/wilayas', {}),
      );

      return data.items;
    },
  });
}

/**
 * Communes for a wilaya as returned by the server.
 * Server answers 200 with [] for wilayas without communes,
 * or 404 NOT_FOUND if invalid.
 */
export function useCommunes(wilayaCode: string | undefined) {
  const { i18n } = useTranslation('shared');
  const language = i18n.resolvedLanguage ?? i18n.language ?? 'en';

  return useQuery({
    queryKey: ['reference', 'communes', wilayaCode, language],
    enabled: !!wilayaCode,
    staleTime: 3_600_000,
    queryFn: async (): Promise<Commune[]> => {
      const data = unwrap(
        await api.GET('/api/v1/reference/wilayas/{wilayaCode}/communes', {
          params: {
            path: { wilayaCode: wilayaCode! },
          },
        }),
      );

      return data.items;
    },
  });
}

/**
 * All active specialties in the platform,
 * ordered by label in the request's language.
 */
export function useSpecialties() {
  const { i18n } = useTranslation('shared');
  const language = i18n.resolvedLanguage ?? i18n.language ?? 'en';

  return useQuery({
    queryKey: ['reference', 'specialties', language],
    staleTime: 3_600_000,
    queryFn: async (): Promise<Specialty[]> => {
      const data = unwrap(
        await api.GET('/api/v1/reference/specialties', {}),
      );

      return data.items;
    },
  });
}

/**
 * Spoken languages for filtering doctors,
 * ordered by label in the request's language.
 */
export function useSpokenLanguages() {
  const { i18n } = useTranslation('shared');
  const language = i18n.resolvedLanguage ?? i18n.language ?? 'en';

  return useQuery({
    queryKey: ['reference', 'languages', language],
    staleTime: 3_600_000,
    queryFn: async (): Promise<SpokenLanguage[]> => {
      const data = unwrap(
        await api.GET('/api/v1/reference/languages', {}),
      );

      return data.items;
    },
  });
}

/**
 * Autocomplete for specialties and services.
 * Must only be called with at least 2 characters (trimmed)
 * and at most 60 characters.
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

      const data = unwrap(
        await api.GET('/api/v1/reference/suggestions', {
          params: {
            query: { q: term },
          },
        }),
      );

      return data.items;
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
      return unwrap(
        await api.GET('/api/v1/reference/support-contact', {}),
      );
    },
  });
}
