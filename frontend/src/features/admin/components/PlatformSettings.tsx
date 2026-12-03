import { useState } from 'react';
import { Alert, Button, Card, Checkbox, Group, NumberInput, Select, SimpleGrid, Skeleton, Stack, Text, TextInput, Title } from '@mantine/core';
import { IconAlertTriangle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { usePlatformSettings, useUpdatePlatformSetting, type PlatformSetting } from '../api/reference';
import { ApiError } from '../../../shared/api/errors';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';

type Scalar = number | string;
const same = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b);

/** How a value reads: units for the numbers, words for the codes this screen knows, any other code as is. */
function useValueLabel() {
  const { t } = useTranslation('admin');
  return (key: PlatformSetting['key'], v: Scalar) => {
    switch (key) {
      case 'CANCELLATION_WINDOW_HOURS':
        return t('settings.unit.hours', { count: Number(v) });
      case 'BOOKING_HORIZON_WEEKS':
        return t('settings.unit.weeks', { count: Number(v) });
      case 'DEFAULT_SLOT_LENGTH_MINUTES':
      case 'LEAD_TIME_MINUTES':
        return t('settings.unit.minutes', { count: Number(v) });
      default:
        return t(`settings.value.${String(v)}`, { defaultValue: String(v) });
    }
  };
}

/** One setting (EP-044): its default and, for limits, the allowed values. Fixed values can't be removed (IN_APP). */
function SettingCard({ setting }: { setting: PlatformSetting }) {
  const { t } = useTranslation('admin');
  const { t: tc } = useTranslation();
  const label = useValueLabel();
  const save = useUpdatePlatformSetting();
  const [value, setValue] = useState(setting.value);
  const [allowed, setAllowed] = useState<Scalar[] | null>(setting.allowedValues);
  const [saved, setSaved] = useState(false);

  const fixed = setting.fixedValues ?? [];
  const model = setting.modelValues ?? setting.allowedValues ?? [];
  const isSet = setting.type === 'TEXT_SET';
  const isChoice = setting.type === 'INTEGER_CHOICE' || setting.type === 'TEXT_CHOICE';
  const dirty = !same(value, setting.value) || !same(allowed, setting.allowedValues);

  // The default must stay inside the allowed values.
  const toggleAllowed = (v: Scalar, on: boolean) => {
    const next = on ? model.filter((m) => m === v || (allowed ?? []).includes(m)) : (allowed ?? []).filter((m) => m !== v);
    setAllowed(next);
    if (isChoice && !next.includes(value as Scalar) && next.length > 0) setValue(next[0]);
    if (isSet && Array.isArray(value)) setValue(value.filter((x) => next.includes(x)));
    setSaved(false);
  };

  const e = save.error instanceof ApiError ? save.error : null;
  const valueError = e?.fieldErrors.find((f) => f.field === 'value');
  const refusal =
    e?.code === 'SETTING_LIMIT_IN_USE' ? (
      <Alert color="yellow" icon={<IconAlertTriangle aria-hidden />} role="alert">
        {t('settings.inUse', {
          value: label(setting.key, e.params.value as Scalar),
          count: Number(e.params.doctorCount) || 0,
        })}
      </Alert>
    ) : e?.code === 'SETTING_VALUE_NOT_ALLOWED' ? (
      <Alert color="yellow" icon={<IconAlertTriangle aria-hidden />} role="alert">
        {t('settings.notAllowed')}
      </Alert>
    ) : save.error && !valueError ? (
      <ErrorNotice error={save.error} />
    ) : null;
  const valueMessage = valueError
    ? valueError.code === 'OUT_OF_RANGE'
      ? t('settings.outOfRange', { min: setting.min, max: setting.max })
      : tc(`fieldErrors.${valueError.code}`, { defaultValue: tc('fieldErrors.unknown') })
    : undefined;

  let input;
  if (setting.type === 'INTEGER') {
    input = (
      <NumberInput
        label={t('settings.value.label')}
        description={setting.min !== null && setting.max !== null ? t('settings.range', { min: setting.min, max: setting.max }) : undefined}
        dir="ltr"
        min={setting.min ?? undefined}
        max={setting.max ?? undefined}
        allowDecimal={false}
        value={typeof value === 'number' ? value : ''}
        onChange={(v) => {
          setValue(v === '' ? 0 : Number(v));
          setSaved(false);
        }}
        error={valueMessage}
      />
    );
  } else if (setting.type === 'EMAIL') {
    input = (
      <TextInput
        label={t('settings.value.label')}
        type="email"
        dir="ltr"
        maxLength={254}
        value={String(value)}
        onChange={(ev) => {
          setValue(ev.currentTarget.value);
          setSaved(false);
        }}
        error={valueMessage}
      />
    );
  } else if (isChoice) {
    input = (
      <Select
        label={t('settings.default')}
        data={(allowed ?? []).map((v) => ({ value: String(v), label: label(setting.key, v) }))}
        value={String(value)}
        onChange={(v) => {
          if (v === null) return;
          setValue(setting.type === 'INTEGER_CHOICE' ? Number(v) : v);
          setSaved(false);
        }}
        allowDeselect={false}
        error={valueMessage}
      />
    );
  } else {
    input = (
      <Checkbox.Group
        label={t('settings.defaultSet')}
        value={Array.isArray(value) ? value : []}
        onChange={(v) => {
          const withFixed = [...new Set([...fixed.map(String), ...v])];
          setValue(withFixed);
          setSaved(false);
        }}
        error={valueMessage}
      >
        <Group gap="md" mt={6}>
          {(allowed ?? []).map((v) => (
            <Checkbox key={String(v)} value={String(v)} label={label(setting.key, v)} disabled={fixed.includes(v)} />
          ))}
        </Group>
      </Checkbox.Group>
    );
  }

  return (
    <Card withBorder padding="md">
      <Stack gap="sm">
        <div>
          <Title order={3} fz="h5">
            {t(`settings.key.${setting.key}`, { defaultValue: setting.key })}
          </Title>
          <Text size="xs" c="dimmed">
            {t(`settings.help.${setting.key}`, { defaultValue: '' })}
          </Text>
        </div>
        {input}
        {(isChoice || isSet) && model.length > 0 && (
          <Stack gap={4}>
            <Text size="sm" fw={500}>
              {t('settings.allowed')}
            </Text>
            <Text size="xs" c="dimmed">
              {t('settings.allowedHelp')}
            </Text>
            <Group gap="md">
              {model.map((v) => (
                <Checkbox
                  key={String(v)}
                  label={label(setting.key, v)}
                  checked={(allowed ?? []).includes(v)}
                  disabled={fixed.includes(v) || ((allowed ?? []).length === 1 && (allowed ?? []).includes(v))}
                  onChange={(ev) => toggleAllowed(v, ev.currentTarget.checked)}
                />
              ))}
            </Group>
          </Stack>
        )}
        {refusal}
        <Group justify="flex-end" gap="sm">
          {saved && !dirty && (
            <Text size="sm" c="teal.8" role="status">
              {t('settings.saved')}
            </Text>
          )}
          <Button
            size="sm"
            loading={save.isPending}
            disabled={!dirty}
            onClick={() =>
              save.mutate(
                { key: setting.key, body: { value, allowedValues: isChoice || isSet ? allowed : setting.allowedValues } },
                {
                  onSuccess: (s) => {
                    setValue(s.value);
                    setAllowed(s.allowedValues);
                    setSaved(true);
                  },
                },
              )
            }
          >
            {t('settings.save')}
          </Button>
        </Group>
      </Stack>
    </Card>
  );
}

/** ADM-05's settings tab (EP-043): the doctor-level defaults and limits, the lead time and the support email. */
export function PlatformSettings() {
  const { t } = useTranslation('admin');
  const q = usePlatformSettings();
  if (q.isLoading) {
    return (
      <SimpleGrid cols={{ base: 1, md: 2 }} spacing="md" aria-busy="true" aria-label={t('loading')}>
        {[0, 1, 2, 3].map((i) => (
          <Skeleton key={i} height={160} />
        ))}
      </SimpleGrid>
    );
  }
  if (q.error || !q.data) return <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />;
  return (
    <Stack gap="sm">
      <Text size="sm" c="dimmed">
        {t('settings.intro')}
      </Text>
      <SimpleGrid cols={{ base: 1, md: 2 }} spacing="md">
        {q.data.items.map((s) => (
          <SettingCard key={s.key} setting={s} />
        ))}
      </SimpleGrid>
    </Stack>
  );
}
