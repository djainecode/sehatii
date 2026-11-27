import { useState } from 'react';
import { Checkbox, Group, NumberInput, Select, Stack } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { useSpokenLanguages } from '../api/reference';
import type { SearchParams } from '../api/useSearchDoctors';

type Props = { params: SearchParams; onChange: (p: Partial<SearchParams>) => void };

/** Spoken language (single choice), coverage agreement, fee range in DA, and the sort. */
export function RefineFilters({ params, onChange }: Props) {
  const { t } = useTranslation('search');
  const languages = useSpokenLanguages();
  const [min, setMin] = useState<number | string>(params.minPrice ?? '');
  const [max, setMax] = useState<number | string>(params.maxPrice ?? '');

  const toNum = (v: number | string) => (v === '' ? undefined : Number(v));
  const bad = toNum(min) !== undefined && toNum(max) !== undefined && toNum(min)! > toNum(max)!;
  const commit = (nextMin: number | string, nextMax: number | string) => {
    const a = toNum(nextMin);
    const b = toNum(nextMax);
    if (a !== undefined && b !== undefined && a > b) return; // inline error shown; nothing sent
    onChange({ minPrice: a, maxPrice: b });
  };

  return (
    <Stack gap="md">
      <Select
        label={t('refine.sort')}
        allowDeselect={false}
        value={params.sort}
        onChange={(v) => v && onChange({ sort: v as SearchParams['sort'] })}
        data={[
          { value: 'EARLIEST', label: t('refine.sortEarliest') },
          { value: 'NAME', label: t('refine.sortName') },
          { value: 'PRICE', label: t('refine.sortPrice') },
        ]}
      />
      <Select
        label={t('refine.language')}
        placeholder={t('refine.anyLanguage')}
        clearable
        value={params.spokenLanguage ?? null}
        onChange={(v) => onChange({ spokenLanguage: v ?? undefined })}
        data={(languages.data ?? []).map((l) => ({ value: l.code, label: l.label }))}
      />
      <Group grow align="flex-start">
        <NumberInput
          label={t('refine.minPrice')}
          min={0}
          allowDecimal={false}
          allowNegative={false}
          value={min}
          onChange={setMin}
          onBlur={() => commit(min, max)}
          error={bad ? t('refine.priceRange') : undefined}
          suffix=" DA"
          dir="ltr"
        />
        <NumberInput
          label={t('refine.maxPrice')}
          min={0}
          allowDecimal={false}
          allowNegative={false}
          value={max}
          onChange={setMax}
          onBlur={() => commit(min, max)}
          error={bad ? t('refine.priceRange') : undefined}
          suffix=" DA"
          dir="ltr"
        />
      </Group>
      <Checkbox
        label={t('refine.coverage')}
        checked={!!params.coverageAgreement}
        onChange={(e) => onChange({ coverageAgreement: e.currentTarget.checked || undefined })}
      />
    </Stack>
  );
}
