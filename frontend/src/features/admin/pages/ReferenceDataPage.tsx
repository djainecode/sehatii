import { useMemo } from 'react';
import { Container, Select, Stack, Tabs, Text, Title } from '@mantine/core';
import { useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useReferenceEntries, type ReferenceKind } from '../api/reference';
import { CsvImportPanel } from '../components/CsvImportPanel';
import { PlatformSettings } from '../components/PlatformSettings';
import { ReferenceTable, labelOf } from '../components/ReferenceTable';
import { useSavedToast } from '../../../shared/ui/SavedToast';

const KINDS = ['wilayas', 'communes', 'specialties', 'languages'] as const satisfies readonly ReferenceKind[];
type Tab = (typeof KINDS)[number] | 'settings';
const TABS: Tab[] = [...KINDS, 'settings'];

/** The communes tab: pick a wilaya, then its communes (EP-036 with parentCode). */
function CommunesTab({ onDone }: { onDone: (m: string) => void }) {
  const { t, i18n } = useTranslation('admin');
  const [sp, setSp] = useSearchParams();
  const wilaya = sp.get('wilaya');
  const wilayas = useReferenceEntries('wilayas');
  const parents = useMemo(
    () => (wilayas.data?.items ?? []).map((w) => ({ value: w.code, label: `${w.code} · ${labelOf(w, i18n.language)}` })),
    [wilayas.data, i18n.language],
  );
  return (
    <Stack gap="md">
      <Select
        label={t('reference.parent.wilayas')}
        placeholder={t('reference.pickParent.wilayas')}
        searchable
        data={parents}
        value={wilaya}
        onChange={(v) => setSp(v ? { tab: 'communes', wilaya: v } : { tab: 'communes' })}
        w={320}
        maw="100%"
      />
      <ReferenceTable kind="communes" parentCode={wilaya} parents={parents} onDone={onDone} />
      <CsvImportPanel kind="communes" />
    </Stack>
  );
}

/** ADM-05: reference data and platform settings, /admin/reference?tab=. One tab per kind, plus the settings. */
export default function ReferenceDataPage() {
  const { t } = useTranslation('admin');
  const [sp, setSp] = useSearchParams();
  const toast = useSavedToast();
  const tab: Tab = TABS.includes(sp.get('tab') as Tab) ? (sp.get('tab') as Tab) : 'wilayas';

  return (
    <Container size="xl" py="lg" w="100%">
      <Stack gap="md">
        <div>
          <Title order={1} fz="h2">
            {t('reference.title')}
          </Title>
          <Text c="dimmed">{t('reference.subtitle')}</Text>
        </div>
        <Tabs value={tab} onChange={(v) => v && setSp(v === 'wilayas' ? {} : { tab: v })} keepMounted={false}>
          <Tabs.List style={{ overflowX: 'auto', flexWrap: 'nowrap' }}>
            {TABS.map((k) => (
              <Tabs.Tab key={k} value={k}>
                {t(`reference.tab.${k}`)}
              </Tabs.Tab>
            ))}
          </Tabs.List>
          {KINDS.map((k) => (
            <Tabs.Panel key={k} value={k} pt="md">
              {k === 'communes' ? (
                <CommunesTab onDone={toast.show} />
              ) : (
                <Stack gap="md">
                  <ReferenceTable kind={k} onDone={toast.show} />
                  <CsvImportPanel kind={k} />
                </Stack>
              )}
            </Tabs.Panel>
          ))}
          <Tabs.Panel value="settings" pt="md">
            <PlatformSettings />
          </Tabs.Panel>
        </Tabs>
      </Stack>
      {toast.node}
    </Container>
  );
}
