import { useMemo } from 'react';
import { Container, Select, Stack, Text, Title } from '@mantine/core';
import { useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useReferenceEntries } from '../api/reference';
import { CsvImportPanel } from '../components/CsvImportPanel';
import { ReferenceTable, labelOf } from '../components/ReferenceTable';
import { useSavedToast } from '../../../shared/ui/SavedToast';

/**
 * ADM-06: service catalog, /admin/services?specialty=. Services belong to one specialty; each row shows how many
 * doctors selected it. A services CSV may hold several specialties (W-89).
 */
export default function ServiceCatalogPage() {
  const { t, i18n } = useTranslation('admin');
  const [sp, setSp] = useSearchParams();
  const toast = useSavedToast();
  const specialty = sp.get('specialty');
  const specialties = useReferenceEntries('specialties');
  const parents = useMemo(
    () => (specialties.data?.items ?? []).map((s) => ({ value: s.code, label: labelOf(s, i18n.language) + (s.active ? '' : ` (${t('reference.inactive')})`) })),
    [specialties.data, i18n.language, t],
  );

  return (
    <Container size="xl" py="lg" w="100%">
      <Stack gap="md">
        <div>
          <Title order={1} fz="h2">
            {t('catalog.title')}
          </Title>
          <Text c="dimmed">{t('catalog.subtitle')}</Text>
        </div>
        <Select
          label={t('reference.parent.specialties')}
          placeholder={t('reference.pickParent.specialties')}
          searchable
          data={parents}
          value={specialty}
          onChange={(v) => setSp(v ? { specialty: v } : {})}
          w={360}
          maw="100%"
        />
        <ReferenceTable kind="services" parentCode={specialty} parents={parents} showUsage onDone={toast.show} />
        <CsvImportPanel kind="services" />
      </Stack>
      {toast.node}
    </Container>
  );
}
