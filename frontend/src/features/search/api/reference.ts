    queryKey: ['reference', 'suggestions', term, language],
    staleTime: 60_000,
    enabled: term.length >= 2,
    queryFn: async (): Promise<Term[]> => {
      if (term.length < 2) return [];
      const data = unwrap(
        await api.GET('/api/v1/reference/suggestions', {
          params: { query: { q: term } },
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
      return unwrap(await api.GET('/api/v1/reference/support-contact', {}));
    },
  });
}
