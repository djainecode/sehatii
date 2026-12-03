import { useState } from 'react';
import { Button, CloseButton, Group, Input, MultiSelect, Paper, SegmentedControl, Select, Stack, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { useCommunes, useWilayas } from '../../search/api/reference';
import type { CoverageArea } from '../api/offerings';

/** One area as a removable chip: "Algiers: Bab Ezzouar, Hydra" or "Boumerdès (whole)". */
function AreaChip({ area, onRemove }: { area: CoverageArea; onRemove: () => void }) {
  const { t } = useTranslation('doctorProfile');
  const wilayas = useWilayas();
  const communes = useCommunes(area.communeCodes ? area.wilayaCode : undefined);
  const wilaya = wilayas.data?.find((w) => w.code === area.wilayaCode)?.label ?? area.wilayaCode;
  const names = area.communeCodes?.map((c) => communes.data?.find((x) => x.code === c)?.label ?? c).join(', ');
  const text = names ? `${wilaya}: ${names}` : `${wilaya} ${t('coverage.whole')}`;
  return (
    <Paper withBorder radius="xl" px="sm" py={4}>
      <Group gap={4} wrap="nowrap">
        <Text size="sm">{text}</Text>
        <CloseButton size="sm" aria-label={t('coverage.remove', { area: text })} onClick={onRemove} />
      </Group>
    </Paper>
  );
}

type Props = { value: CoverageArea[]; onChange: (value: CoverageArea[]) => void; error?: string };

/**
 * DOC-06 B: the areas a home-visit offering covers (W-59). One wilaya at a time, either whole or chosen communes;
 * a wilaya without a commune list can only be added whole (the same rule as SHR-01).
 */
export function CoverageAreasField({ value, onChange, error }: Props) {
  const { t } = useTranslation('doctorProfile');
  const wilayas = useWilayas();
  const [wilayaCode, setWilayaCode] = useState<string | null>(null);
  const [mode, setMode] = useState<'whole' | 'communes'>('whole');
  const [picked, setPicked] = useState<string[]>([]);
  const communes = useCommunes(wilayaCode ?? undefined);
  const hasCommunes = (communes.data?.length ?? 0) > 0;
  const effectiveMode = hasCommunes ? mode : 'whole';
  const canAdd = !!wilayaCode && (effectiveMode === 'whole' || picked.length > 0);

  const add = () => {
    if (!wilayaCode) return;
    const area: CoverageArea = { wilayaCode, communeCodes: effectiveMode === 'whole' ? null : picked };
    onChange([...value.filter((a) => a.wilayaCode !== wilayaCode), area]);
    setWilayaCode(null);
    setPicked([]);
    setMode('whole');
  };

  return (
    <Stack gap="sm">
      <Input.Wrapper label={t('coverage.title')} required error={error} description={t('coverage.help')} inputWrapperOrder={['label', 'description', 'input', 'error']}>
        <Stack gap="sm" mt={4}>
          <Select
            label={t('location.wilaya')}
            placeholder={t('choose')}
            searchable
            data={(wilayas.data ?? []).map((w) => ({ value: w.code, label: `${w.code} · ${w.label}` }))}
            value={wilayaCode}
            onChange={(v) => {
              setWilayaCode(v);
              setPicked([]);
            }}
            nothingFoundMessage={t('noMatch')}
          />
          {wilayaCode && hasCommunes && (
            <SegmentedControl
              value={mode}
              onChange={(v) => setMode(v as 'whole' | 'communes')}
              data={[
                { value: 'whole', label: t('coverage.wholeWilaya') },
                { value: 'communes', label: t('coverage.chooseCommunes') },
              ]}
            />
          )}
          {wilayaCode && hasCommunes && mode === 'communes' && (
            <MultiSelect
              label={t('coverage.communes')}
              searchable
              data={(communes.data ?? []).map((c) => ({ value: c.code, label: c.label }))}
              value={picked}
              onChange={setPicked}
              maxValues={100}
            />
          )}
          {wilayaCode && communes.isSuccess && !hasCommunes && (
            <Text size="sm" c="dimmed">
              {t('coverage.noCommuneList')}
            </Text>
          )}
          <Button variant="light" disabled={!canAdd} onClick={add} style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}>
            {t('coverage.add')}
          </Button>
        </Stack>
      </Input.Wrapper>

      <Text size="sm" fw={500}>
        {t('coverage.yourAreas')}
      </Text>
      {value.length === 0 ? (
        <Text size="sm" c="dimmed">
          {t('coverage.none')}
        </Text>
      ) : (
        <Group gap="xs">
          {value.map((a) => (
            <AreaChip key={a.wilayaCode} area={a} onRemove={() => onChange(value.filter((x) => x.wilayaCode !== a.wilayaCode))} />
          ))}
        </Group>
      )}
      <Text size="sm" c="dimmed">
        {t('coverage.addressAtBooking')}
      </Text>
    </Stack>
  );
}
