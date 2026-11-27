import { useEffect, useMemo, useRef, useState } from 'react';
import { Accordion, Button, Card, Container, Grid, Group, Skeleton, Stack, Text, Title } from '@mantine/core';
import { IconMap } from '@tabler/icons-react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useSearchDoctors, type SearchParams } from '../api/useSearchDoctors';
import { parseSearch, toSearchString } from '../lib/searchParams';
import { SearchForm } from '../components/SearchForm';
import { RefineFilters } from '../components/RefineFilters';
import { ResultCard } from '../components/ResultCard';
import { ResultsMap } from '../components/ResultsMap';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { EmptyState } from '../../../shared/ui/EmptyState';
import { Pager } from '../../../shared/ui/Pager';
import { useIsWide } from '../../../shared/lib/useIsWide';
import { ApiError } from '../../../shared/api/errors';

/** SHR-02: results and map. Every filter lives in the address. */
export default function SearchPage() {
  const { t } = useTranslation('search');
  const [sp] = useSearchParams();
  const navigate = useNavigate();
  const wide = useIsWide();
  const params = useMemo(() => parseSearch(sp), [sp]);
  const query = useSearchDoctors(params);
  const [highlight, setHighlight] = useState<string | null>(null);
  const [showMap, setShowMap] = useState(false);
  const listRef = useRef<HTMLDivElement>(null);

  const go = (next: Partial<SearchParams>, keepPage = false) =>
    navigate({ pathname: '/search', search: toSearchString({ ...params, ...next, page: keepPage ? (next.page ?? params.page) : 1 }) });

  const data = query.data;
  const items = data?.items ?? [];

  // A page beyond the last: the empty state links back to page 1 (handled below).
  useEffect(() => {
    if (highlight) listRef.current?.querySelector('[data-highlighted]')?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
  }, [highlight]);

  const fewInPerson = params.visitType === 'IN_PERSON' && data && data.totalItems < 3;
  const rateLimited = query.error instanceof ApiError && query.error.status === 429;

  const initialTerm = data?.term ?? null;

  const tryVideo = (
    <Card withBorder padding="md">
      <Stack gap="xs" align="flex-start">
        <Text fw={600}>{t('results.tryVideoTitle')}</Text>
        <Text size="sm" c="dimmed">
          {t('results.tryVideoBody')}
        </Text>
        <Button variant="light" onClick={() => go({ visitType: 'VIDEO', wilayaCode: undefined, communeCode: undefined })} style={{ minHeight: 'var(--touch-target)' }}>
          {t('results.tryVideoAction')}
        </Button>
      </Stack>
    </Card>
  );

  const list = (
    <Stack gap="md" ref={listRef}>
      {query.isLoading ? (
        <>
          {[0, 1, 2].map((i) => (
            <Skeleton key={i} height={180} radius="md" />
          ))}
        </>
      ) : query.isError ? (
        <ErrorNotice error={query.error} onRetry={() => void query.refetch()} title={rateLimited ? undefined : undefined} />
      ) : items.length === 0 ? (
        <Stack gap="md">
          <EmptyState title={t('results.emptyTitle')} body={t('results.emptyBody')} />
          <Group justify="center" gap="sm">
            {params.visitType !== 'VIDEO' && (
              <Button variant="light" onClick={() => go({ visitType: 'VIDEO', wilayaCode: undefined, communeCode: undefined })}>
                {t('results.tryVideoAction')}
              </Button>
            )}
            {(params.wilayaCode || params.communeCode) && (
              <Button variant="light" onClick={() => go({ wilayaCode: undefined, communeCode: undefined })}>
                {t('results.anyPlace')}
              </Button>
            )}
            {(params.from || params.to) && (
              <Button variant="light" onClick={() => go({ from: undefined, to: undefined })}>
                {t('results.anyDay')}
              </Button>
            )}
            {params.page > 1 && (
              <Button variant="light" onClick={() => go({ page: 1 }, true)}>
                {t('results.backToFirst')}
              </Button>
            )}
          </Group>
        </Stack>
      ) : (
        <>
          {items.map((r) => (
            <ResultCard key={r.doctor.slug} result={r} highlighted={highlight === r.doctor.slug} onHighlight={setHighlight} />
          ))}
          {fewInPerson && tryVideo}
          <Pager page={data!.page} totalPages={data!.totalPages} totalItems={data!.totalItems} onPage={(page) => go({ page }, true)} />
        </>
      )}
    </Stack>
  );

  const filters = (
    <Accordion variant="contained" multiple>
      <Accordion.Item value="search">
        <Accordion.Control>{t('results.changeSearch')}</Accordion.Control>
        <Accordion.Panel>
          <SearchForm
            key={sp.toString()}
            initialTerm={initialTerm}
            initial={{ visitType: params.visitType, wilayaCode: params.wilayaCode ?? '', communeCode: params.communeCode ?? '' }}
            onSubmit={(p) => go({ ...p })}
          />
        </Accordion.Panel>
      </Accordion.Item>
      <Accordion.Item value="refine">
        <Accordion.Control>{t('results.refine')}</Accordion.Control>
        <Accordion.Panel>
          <RefineFilters params={params} onChange={(p) => go(p)} />
        </Accordion.Panel>
      </Accordion.Item>
    </Accordion>
  );

  const map = <ResultsMap results={items} highlightedSlug={highlight} onSelect={setHighlight} />;

  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        <Title order={1} fz="h2">
          {initialTerm ? t('results.titleFor', { term: initialTerm.label }) : t('results.title')}
        </Title>
        {filters}
        {wide ? (
          <Grid gap="lg" align="flex-start">
            <Grid.Col span={7}>{list}</Grid.Col>
            <Grid.Col span={5} style={{ position: 'sticky', top: 'calc(60px + var(--mantine-spacing-md))', height: '70vh' }}>
              {map}
            </Grid.Col>
          </Grid>
        ) : (
          <Stack gap="md">
            <Button variant="default" leftSection={<IconMap size={18} aria-hidden />} onClick={() => setShowMap((v) => !v)} aria-expanded={showMap} style={{ minHeight: 'var(--touch-target)' }}>
              {showMap ? t('map.hide') : t('map.show')}
            </Button>
            {showMap && <div style={{ height: '40vh' }}>{map}</div>}
            {list}
          </Stack>
        )}
      </Stack>
    </Container>
  );
}
