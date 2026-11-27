import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import { acceptLanguage } from '../../../shared/api/lang';
import type { components } from '../../../shared/api/schema';
import { searchDemo } from '../../../shared/mock/demoDoctors';

export type SearchPage = components['schemas']['SearchPage'];
export type SearchResult = components['schemas']['SearchResult'];

/** Every filter lives in the address, so back and share work. */
export type SearchParams = {
  visitType: 'IN_PERSON' | 'VIDEO' | 'HOME';
  specialtyCode?: string;
  serviceCode?: string;
  wilayaCode?: string;
  communeCode?: string;
  from?: string;
  to?: string;
  spokenLanguage?: string;
  coverageAgreement?: boolean;
  minPrice?: number;
  maxPrice?: number;
  sort: 'EARLIEST' | 'NAME' | 'PRICE';
  page: number;
  size: number;
};

export function useSearchDoctors(p: SearchParams) {
  return useQuery({
    queryKey: ['search', p, acceptLanguage()],
    placeholderData: keepPreviousData,
    queryFn: async () => {
      if (__USE_MOCK__) return searchDemo(p, acceptLanguage()) as SearchPage;
      return unwrap(
        await api.GET('/api/v1/search/doctors', {
          params: {
            query: {
              visitType: p.visitType,
              specialtyCode: p.specialtyCode,
              serviceCode: p.serviceCode,
              wilayaCode: p.wilayaCode,
              communeCode: p.communeCode,
              from: p.from,
              to: p.to,
              spokenLanguage: p.spokenLanguage ? [p.spokenLanguage] : undefined,
              coverageAgreement: p.coverageAgreement,
              minPrice: p.minPrice,
              maxPrice: p.maxPrice,
              sort: p.sort,
              page: p.page,
              size: p.size,
            },
            header: { 'Accept-Language': acceptLanguage() },
          },
        }),
      );
    },
  });
}
