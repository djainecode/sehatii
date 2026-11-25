import { Container, Stack, Text, Title } from '@mantine/core';
import { useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { SearchForm } from '../components/SearchForm';
import { toSearchString } from '../lib/searchParams';

/** SHR-01: home and search form. Public; a logged-in doctor or admin sees the same page. */
export default function HomePage() {
  const { t } = useTranslation('search');
  const navigate = useNavigate();
  return (
    <Container size="xs" py="xl" style={{ maxWidth: 'var(--narrow-column)' }}>
      <Stack gap="lg">
        <Stack gap={4}>
          <Title order={1}>{t('home.title')}</Title>
          <Text c="dimmed">{t('home.subtitle')}</Text>
        </Stack>
        <SearchForm onSubmit={(p) => navigate({ pathname: '/search', search: toSearchString({ ...p, sort: 'EARLIEST', page: 1 }) })} />
      </Stack>
    </Container>
  );
}
