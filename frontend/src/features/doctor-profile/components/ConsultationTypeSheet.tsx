import { useEffect } from 'react';
import { Button, Drawer, Group, Modal, NumberInput, Stack, Text, TextInput, Textarea } from '@mantine/core';
import { useForm } from '@mantine/form';
import { useTranslation } from 'react-i18next';
import { useSaveConsultationType, type ConsultationType } from '../api/services';
import { ApiError } from '../../../shared/api/errors';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { useIsWide } from '../../../shared/lib/useIsWide';

type Props = {
  opened: boolean;
  onClose: () => void;
  /** null: a new type. */
  type: ConsultationType | null;
  step: number;
  onSaved: () => void;
};

type Values = { name: string; durationMinutes: number | string; price: number | string; description: string };

/**
 * DOC-07 C: the consultation type sheet (phone) or modal (wide). The Active switch stays on the card (correction CN-5).
 * TYPE_DURATION_NOT_MULTIPLE sits under Duration and names the offering and its step.
 */
export function ConsultationTypeSheet({ opened, onClose, type, step, onSaved }: Props) {
  const { t } = useTranslation('doctorProfile');
  const { t: tc } = useTranslation();
  const { t: tu } = useTranslation('practiceUi');
  const wide = useIsWide();
  const save = useSaveConsultationType(type?.id ?? null);

  const form = useForm<Values>({
    initialValues: { name: '', durationMinutes: step, price: '', description: '' },
    validate: {
      name: (v) => (v.trim() ? null : tc('fieldErrors.REQUIRED')),
      durationMinutes: (v) => {
        const n = Number(v);
        if (v === '' || !Number.isInteger(n)) return tc('fieldErrors.REQUIRED');
        if (n > 240 || n < step || n % step !== 0) return t('types.durationStep', { step });
        return null;
      },
      price: (v) => (v === '' || (Number.isInteger(Number(v)) && Number(v) >= 0) ? null : tc('fieldErrors.OUT_OF_RANGE')),
      description: (v) => (v.length <= 200 ? null : tc('fieldErrors.TOO_LONG')),
    },
  });

  // A fresh form each time the sheet opens.
  useEffect(() => {
    if (!opened) return;
    form.setValues({
      name: type?.name ?? '',
      durationMinutes: type?.durationMinutes ?? step,
      price: type?.price ?? '',
      description: type?.description ?? '',
    });
    form.clearErrors();
    save.reset();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [opened, type?.id]);

  // CMP-11: field errors on their fields; the duration one names the offering and its step.
  useEffect(() => {
    const e = save.error;
    if (!(e instanceof ApiError)) return;
    for (const fe of e.fieldErrors) {
      if (fe.code === 'TYPE_DURATION_NOT_MULTIPLE') {
        const p = fe.params ?? {};
        form.setFieldError(
          'durationMinutes',
          t('types.notMultiple', {
            minutes: Number(form.values.durationMinutes),
            offering: tu(`offering.${String(p.offeringType ?? '')}`),
            slot: Number(p.slotLengthMinutes ?? step),
          }),
        );
      } else if (fe.field in form.values) {
        form.setFieldError(fe.field, tc(`fieldErrors.${fe.code}`, { defaultValue: tc('fieldErrors.unknown') }));
      }
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [save.error]);

  const submit = form.onSubmit((v) =>
    save.mutate(
      {
        name: v.name.trim(),
        durationMinutes: Number(v.durationMinutes),
        price: v.price === '' ? null : Number(v.price),
        description: v.description.trim() || null,
      },
      { onSuccess: onSaved },
    ),
  );

  const placed = save.error instanceof ApiError && save.error.fieldErrors.length > 0;

  const body = (
    <form onSubmit={submit} noValidate>
    <Stack gap="sm">
      <TextInput label={t('types.name')} required maxLength={60} {...form.getInputProps('name')} />
      <NumberInput
        label={t('types.duration')}
        description={t('types.durationHelp', { step })}
        inputWrapperOrder={['label', 'input', 'description', 'error']}
        required
        step={step}
        min={step}
        max={240}
        allowDecimal={false}
        allowNegative={false}
        inputMode="numeric"
        rightSection={<Text size="sm" c="dimmed">min</Text>}
        dir="ltr"
        {...form.getInputProps('durationMinutes')}
      />
      <NumberInput
        label={t('types.price')}
        description={t('types.priceHelp')}
        inputWrapperOrder={['label', 'input', 'description', 'error']}
        min={0}
        max={1_000_000}
        allowDecimal={false}
        allowNegative={false}
        inputMode="numeric"
        rightSection={<Text size="sm" c="dimmed">DA</Text>}
        dir="ltr"
        {...form.getInputProps('price')}
      />
      <Textarea
        label={t('types.description')}
        description={t('types.descriptionHelp')}
        inputWrapperOrder={['label', 'input', 'description', 'error']}
        maxLength={200}
        autosize
        minRows={2}
        {...form.getInputProps('description')}
      />
      <Text size="sm" c="dimmed">
        {t('types.durationNote')}
      </Text>
      {save.error && !placed ? <ErrorNotice error={save.error} /> : null}
      <Group justify="flex-end" gap="sm">
        <Button variant="default" onClick={onClose} disabled={save.isPending} style={{ minHeight: 'var(--touch-target)' }}>
          {t('edit.cancel')}
        </Button>
        <Button type="submit" loading={save.isPending} style={{ minHeight: 'var(--touch-target)' }}>
          {t('types.save')}
        </Button>
      </Group>
    </Stack>
    </form>
  );

  const title = type ? t('types.editTitle') : t('types.addTitle');
  return wide ? (
    <Modal opened={opened} onClose={onClose} title={title} centered>
      {body}
    </Modal>
  ) : (
    <Drawer opened={opened} onClose={onClose} title={title} position="bottom" size="auto">
      {body}
    </Drawer>
  );
}
