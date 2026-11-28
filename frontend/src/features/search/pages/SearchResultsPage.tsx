import { Alert, Badge, Button, Card, Container, Group, Loader, Select, SimpleGrid, Stack, Text, Title } from '@mantine/core';
import { useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../../../shared/api/client';
import i18n from '../../../shared/i18n/i18n';

const algeriaDateTime = (value: string) => new Intl.DateTimeFormat(i18n.language, {
  dateStyle: 'medium', timeStyle: 'short', timeZone: 'Africa/Algiers',
}).format(new Date(value));

export function SearchResultsPage() {
  const [params, setParams] = useSearchParams();
  const visitType = params.get('visitType') ?? 'IN_PERSON';
  const sort = params.get('sort') ?? 'EARLIEST';
  const { data, error, isLoading } = useQuery({
    queryKey: ['doctor-search', visitType, sort, i18n.language],
    queryFn: async () => {
      const result = await api.GET('/api/v1/search/doctors', {
        params: { query: { visitType: visitType as 'IN_PERSON' | 'VIDEO' | 'HOME', sort: sort as 'EARLIEST' | 'NAME' }, header: { 'Accept-Language': i18n.language as 'ar' | 'fr' | 'en' } },
      });
      if (!result.response.ok) throw new Error('Unable to load doctors');
      return result.data;
    },
  });

  const update = (name: string, value: string | null) => {
    const next = new URLSearchParams(params);
    if (value) next.set(name, value); else next.delete(name);
    setParams(next);
  };

  return <Container size="lg" py="xl"><Stack gap="lg">
    <div><Title order={1}>Find a doctor</Title><Text c="dimmed">Search availability in Algeria.</Text></div>
    <Group align="end">
      <Select label="Visit type" value={visitType} onChange={(value) => update('visitType', value)} data={[{ value: 'IN_PERSON', label: 'In person' }, { value: 'VIDEO', label: 'Video' }, { value: 'HOME', label: 'Home visit' }]} />
      <Select label="Sort" value={sort} onChange={(value) => update('sort', value)} data={[{ value: 'EARLIEST', label: 'Earliest availability' }, { value: 'NAME', label: 'Name' }]} />
    </Group>
    {isLoading && <Loader />}
    {error && <Alert color="red">The doctor search is unavailable. Please try again.</Alert>}
    {data?.items.length === 0 && <Alert color="blue">No doctors match these filters.</Alert>}
    <SimpleGrid cols={{ base: 1, sm: 2 }}>
      {data?.items.map((result) => <Card key={result.doctor.slug} withBorder radius="md" padding="lg"><Stack gap="sm">
        <Group justify="space-between"><Title order={3}>{result.doctor.firstName} {result.doctor.familyName}</Title>{result.doctor.verified && <Badge color="teal">Verified</Badge>}</Group>
        <Text>{result.doctor.specialtyLabel}</Text><Text size="sm" c="dimmed">{result.doctor.locationLine.label}</Text>
        <Group gap="xs">{result.doctor.spokenLanguages.map((language) => <Badge key={language.code} variant="light">{language.label}</Badge>)}{result.doctor.videoAvailable && <Badge variant="light">Video</Badge>}</Group>
        {result.doctor.phoneOnly ? <Text size="sm">Contact: {result.doctor.publicPhone}</Text> : result.nextAvailableAt ? <Text size="sm">Next: {algeriaDateTime(result.nextAvailableAt)}</Text> : <Text size="sm" c="dimmed">No availability in the coming weeks.</Text>}
        <Button component={Link} to={`/doctors/${result.doctor.slug}`}>View doctor</Button>
      </Stack></Card>)}
    </SimpleGrid>
  </Stack></Container>;
}
