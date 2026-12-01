
import { useMemo, useState, useEffect } from 'react';
import {
  Alert,
  Anchor,
  Autocomplete,
  Button,
  Loader,
  Select,
  SegmentedControl,
  Stack,
  Text,
} from '@mantine/core';
import { useDebouncedValue } from '@mantine/hooks';
import { DatePickerInput } from '@mantine/dates';
import { useForm } from '@mantine/form';
import { IconSearch } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';

import {
  useCommunes,
  useSuggestions,
  useWilayas,
} from '../api/reference';

import { endOfWeek } from '../lib/searchParams';
import { addDaysLocal, todayLocal } from '../../../shared/lib/format';
import { MAX_HORIZON_DAYS } from '../../../shared/lib/config';
import type { SearchParams } from '../api/useSearchDoctors';
import type { components } from '../../../shared/api/schema';
import { ApiError } from '../../../shared/api/errors';

type Term = components['schemas']['TermSuggestion'];
type DateMode = 'any' | 'today' | 'week' | 'pick';

export type SearchFormValues = {
  visitType: SearchParams['visitType'];
  specialtyText: string;
  wilayaCode: string;
  communeCode: string;
  dateMode: DateMode;
  pickedDate: string | null;
};

type Props = {
  initial?: Partial<SearchFormValues>;
  initialTerm?: {
    kind: 'SPECIALTY' | 'SERVICE';
    code: string;
    label: string;
  } | null;
  onSubmit: (
    p: Pick<
      SearchParams,
      | 'visitType'
      | 'specialtyCode'
      | 'serviceCode'
      | 'wilayaCode'
      | 'communeCode'
      | 'from'
      | 'to'
    >,
  ) => void;
};

/** SHR-01's form. Every field is optional; Home visit needs a wilaya; Video hides the place. */
export function SearchForm({ initial, initialTerm, onSubmit }: Props) {
  const { t } = useTranslation('search');

  const [picked, setPicked] = useState<
    Pick<Term, 'kind' | 'code' | 'label'> | null
  >(initialTerm ?? null);

  const form = useForm<SearchFormValues>({
    initialValues: {
      visitType: 'IN_PERSON',
      specialtyText: initialTerm?.label ?? '',
      wilayaCode: '',
      communeCode: '',
      dateMode: 'any',
      pickedDate: null,
      ...initial,
    },
    validate: {
      wilayaCode: (v, values) =>
        values.visitType === 'VIDEO' || v
          ? null
          : values.visitType === 'HOME'
            ? t('form.homeNeedsWilaya')
            : t('form.chooseWilaya'),

      specialtyText: (v) =>
        !v.trim()
          ? t('form.chooseSpecialty')
          : !picked
            ? t('form.pickFromList')
            : null,
    },
  });

  const [debouncedSpecialty] = useDebouncedValue(
    form.values.specialtyText,
    250,
  );

  const wilayas = useWilayas();
  const communes = useCommunes(form.values.wilayaCode || undefined);
  const suggestions = useSuggestions(debouncedSpecialty);

  const setFieldValue = form.setFieldValue;

  // If a wilaya code doesn't exist (404), reset the selection.
  useEffect(() => {
    if (
      communes.isError &&
      communes.error instanceof ApiError &&
      communes.error.status === 404
    ) {
      setFieldValue('wilayaCode', '');
      setFieldValue('communeCode', '');
    }
  }, [communes.isError, communes.error, setFieldValue]);

  const terms = useMemo(
    () => suggestions.data ?? [],
    [suggestions.data],
  );

  const showPlace = form.values.visitType !== 'VIDEO';
  const today = todayLocal();

  const noMatch =
    suggestions.isSuccess &&
    terms.length === 0 &&
    form.values.specialtyText.trim().length >= 2 &&
    !picked;

  const submit = form.onSubmit((v) => {
    let from: string | undefined;
    let to: string | undefined;

    if (v.dateMode === 'today') {
      from = to = today;
    }

    if (v.dateMode === 'week') {
      from = today;
      to = endOfWeek(today);
    }

    if (v.dateMode === 'pick' && v.pickedDate) {
      from = to = v.pickedDate;
    }

    onSubmit({
      visitType: v.visitType,
      specialtyCode:
        picked?.kind === 'SPECIALTY' ? picked.code : undefined,
      serviceCode:
        picked?.kind === 'SERVICE' ? picked.code : undefined,
      wilayaCode: showPlace ? v.wilayaCode || undefined : undefined,
      communeCode: showPlace ? v.communeCode || undefined : undefined,
      from,
      to,
    });
  });

  return (
    <form onSubmit={submit} noValidate>
      <Stack gap="md">
        <SegmentedControl
          fullWidth
          aria-label={t('form.visitType')}
          value={form.values.visitType}
          onChange={(v) => {
            form.setFieldValue(
              'visitType',
              v as SearchFormValues['visitType'],
            );

            if (v === 'VIDEO') {
              form.setFieldValue('wilayaCode', '');
              form.setFieldValue('communeCode', '');
            }
          }}
          data={[
            { value: 'IN_PERSON', label: t('form.inPerson') },
            { value: 'VIDEO', label: t('form.video') },
            { value: 'HOME', label: t('form.home') },
          ]}
          styles={{
            label: {
              minHeight: 'var(--touch-target)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
            },
          }}
        />

        <Autocomplete
          label={t('form.specialty')}
          required
          placeholder={t('form.specialtyPlaceholder')}
          data={Array.from(new Set(terms.map((x) => x.label)))}
          value={form.values.specialtyText}
          onChange={(v) => {
            form.setFieldValue('specialtyText', v);

            if (picked && picked.label !== v) {
              setPicked(null);
            }
          }}
          onOptionSubmit={(label) => {
            const term = terms.find((x) => x.label === label);

            if (term) {
              setPicked({
                kind: term.kind,
                code: term.code,
                label: term.label,
              });
            }
          }}
          error={form.errors.specialtyText}
          filter={({ options }) => options}
          comboboxProps={{ withinPortal: true }}
        />

        {noMatch && (
          <Text size="sm" c="dimmed" role="status">
            {t('form.noMatch')}
          </Text>
        )}

        {suggestions.isError && (
          <Alert color="yellow" p="xs">
            {t('form.listFailed')}{' '}
            <Anchor
              component="button"
              type="button"
              onClick={() => void suggestions.refetch()}
            >
              {t('form.retry')}
            </Anchor>
          </Alert>
        )}

        {showPlace && (
          <>
            <Select
              label={
                form.values.visitType === 'HOME'
                  ? t('form.wilayaRequired')
                  : t('form.wilaya')
              }
              placeholder={t('form.wilayaPlaceholder')}
              searchable
              clearable
              data={(wilayas.data ?? []).map((w) => ({
                value: w.code,
                label: w.label,
              }))}
              value={form.values.wilayaCode || null}
              onChange={(v) => {
                form.setFieldValue('wilayaCode', v ?? '');
                form.setFieldValue('communeCode', '');
              }}
              error={form.errors.wilayaCode}
              rightSection={
                wilayas.isLoading ? <Loader size="xs" /> : undefined
              }
              required
            />

            <Select
              label={t('form.commune', {
                defaultValue: 'Commune',
              })}
              placeholder={t('form.communePlaceholder', {
                defaultValue: 'Choose a commune',
              })}
              searchable
              clearable
              data={(communes.data ?? []).map((c) => ({
                value: c.code,
                label: c.label,
              }))}
              value={form.values.communeCode || null}
              onChange={(v) => {
                form.setFieldValue('communeCode', v ?? '');
              }}
              error={form.errors.communeCode}
              disabled={!form.values.wilayaCode}
              nothingFoundMessage={t('form.noCommunes', {
                defaultValue: 'No communes listed for this wilaya',
              })}
              rightSection={
                communes.isLoading ? <Loader size="xs" /> : undefined
              }
            />
          </>
        )}

        <Stack gap={6}>
          <Text size="sm" fw={500} id="date-label">
            {t('form.when')}
          </Text>

          <SegmentedControl
            fullWidth
            aria-labelledby="date-label"
            value={form.values.dateMode}
            onChange={(v) =>
              form.setFieldValue('dateMode', v as DateMode)
            }
            data={[
              { value: 'any', label: t('form.anyDay') },
              { value: 'today', label: t('form.today') },
              { value: 'week', label: t('form.thisWeek') },
              { value: 'pick', label: t('form.pickDate') },
            ]}
            styles={{
              label: {
                minHeight: 'var(--touch-target)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              },
            }}
          />

          {form.values.dateMode === 'pick' && (
            <DatePickerInput
              aria-label={t('form.pickDate')}
              value={form.values.pickedDate}
              onChange={(v) =>
                form.setFieldValue('pickedDate', v as string | null)
              }
              minDate={today}
              maxDate={addDaysLocal(today, MAX_HORIZON_DAYS)}
              firstDayOfWeek={6}
              valueFormat="DD/MM/YYYY"
              dir="ltr"
            />
          )}
        </Stack>

        <Button
          type="submit"
          size="md"
          leftSection={<IconSearch size={18} aria-hidden />}
          style={{ minHeight: 'var(--touch-target)' }}
        >
          {t('form.submit')}
        </Button>
      </Stack>
    </form>
  );
}
