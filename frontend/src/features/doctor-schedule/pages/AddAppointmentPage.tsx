import { useEffect, useMemo, useState } from 'react';
import { Alert, Anchor, Button, Card, Container, Grid, Group, Select, Skeleton, Stack, Text, TextInput, Textarea, Title } from '@mantine/core';
import { IconChevronLeft, IconInfoCircle } from '@tabler/icons-react';
import { Link, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useOfferings } from '../../doctor-profile/api/offerings';
import { useConsultationTypes } from '../../doctor-profile/api/services';
import { practiceSlotSource, useCreateManualAppointment } from '../api/agenda';
import { ApiError } from '../../../shared/api/errors';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr } from '../../../shared/ui/Ltr';
import { OfferingBadge } from '../../../shared/ui/OfferingBadge';
import { SlotPicker } from '../../../shared/ui/SlotPicker';
import { formatDayTime, localDateOf } from '../../../shared/lib/format';
import { useIdempotencyKey } from '../../../shared/lib/idempotency';
import { useIsWide } from '../../../shared/lib/useIsWide';

type Patient = { firstName: string; familyName: string; phone: string; email: string; address: string };
const EMPTY: Patient = { firstName: '', familyName: '', phone: '', email: '', address: '' };
type FieldKey = 'firstName' | 'familyName' | 'phone' | 'email' | 'address';

/** The server's field names (patient.firstName, patientAddress) to the form's. */
const FIELD_OF: Record<string, FieldKey> = {
  'patient.firstName': 'firstName',
  'patient.familyName': 'familyName',
  'patient.phone': 'phone',
  'patient.email': 'email',
  patientAddress: 'address',
};

/**
 * DOC-03: add a phone or walk-in appointment, /doctor/appointments/new. The same grid and booking engine as online
 * booking, without the lead time (FR-BKG-10); no OTP, the patient is marked entered by the doctor (FR-IDL-03).
 */
export default function AddAppointmentPage() {
  const { t, i18n } = useTranslation('doctorSchedule');
  const { t: tc } = useTranslation();
  const navigate = useNavigate();
  const wide = useIsWide();
  const offerings = useOfferings();
  const types = useConsultationTypes();
  const create = useCreateManualAppointment();
  const key = useIdempotencyKey();

  const active = useMemo(() => (offerings.data?.items ?? []).filter((o) => o.active), [offerings.data]);
  const activeTypes = useMemo(() => (types.data?.items ?? []).filter((x) => x.active), [types.data]);

  const [offeringId, setOfferingId] = useState<number | null>(null);
  const [typeId, setTypeId] = useState<number | null>(null);
  const [startAt, setStartAt] = useState<string | null>(null);
  const [patient, setPatient] = useState<Patient>(EMPTY);
  const [errors, setErrors] = useState<Partial<Record<FieldKey, string>>>({});
  const [refresh, setRefresh] = useState(0);

  // One offering: chosen for the doctor.
  useEffect(() => {
    if (offeringId === null && active.length === 1) setOfferingId(active[0].id);
  }, [active, offeringId]);

  const offering = active.find((o) => o.id === offeringId) ?? null;
  const home = offering?.type === 'HOME';
  const source = useMemo(
    () => (offeringId === null ? null : { ...practiceSlotSource(offeringId, typeId), key: ['practice-new', offeringId, typeId, refresh] }),
    [offeringId, typeId, refresh],
  );

  // Server field errors sit under their fields (CMP-11).
  useEffect(() => {
    const e = create.error;
    if (!(e instanceof ApiError)) return;
    const next: Partial<Record<FieldKey, string>> = {};
    for (const fe of e.fieldErrors) {
      const f = FIELD_OF[fe.field];
      if (f) next[f] = tc(`fieldErrors.${fe.code}`, { defaultValue: tc('fieldErrors.unknown') });
    }
    if (e.code === 'PHONE_NOT_ACCEPTED') next.phone = tc('fieldErrors.PHONE_NOT_ACCEPTED');
    setErrors(next);
    // A taken time: the picker reloads and the doctor picks again.
    if (e.code === 'SLOT_TAKEN' || e.code === 'SLOT_NOT_AVAILABLE') {
      setStartAt(null);
      setRefresh((r) => r + 1);
    }
  }, [create.error, tc]);

  const set = (k: FieldKey, v: string) => {
    setPatient((p) => ({ ...p, [k]: v }));
    setErrors((e) => ({ ...e, [k]: undefined }));
    // A new attempt once the doctor edits (CV-12).
    key.renew();
  };

  const submit = () => {
    const next: Partial<Record<FieldKey, string>> = {};
    if (!patient.firstName.trim()) next.firstName = tc('fieldErrors.REQUIRED');
    if (!patient.familyName.trim()) next.familyName = tc('fieldErrors.REQUIRED');
    if (home && !patient.address.trim()) next.address = tc('fieldErrors.REQUIRED');
    setErrors(next);
    if (Object.keys(next).length > 0 || offeringId === null || !startAt) {
      setTimeout(() => document.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus(), 0);
      return;
    }
    create.mutate(
      {
        offeringId,
        consultationTypeId: typeId,
        startAt,
        patient: {
          firstName: patient.firstName.trim(),
          familyName: patient.familyName.trim(),
          phone: patient.phone.trim() || null,
          email: patient.email.trim() || null,
        },
        patientAddress: home ? patient.address.trim() : null,
        idempotencyKey: key.get(),
      },
      { onSuccess: (a) => navigate(`/doctor/agenda?view=day&date=${localDateOf(a.startAt)}`) },
    );
  };

  const fieldPlaced = create.error instanceof ApiError && (create.error.fieldErrors.some((f) => FIELD_OF[f.field]) || create.error.code === 'PHONE_NOT_ACCEPTED');
  const slotRefused = create.error instanceof ApiError && (create.error.code === 'SLOT_TAKEN' || create.error.code === 'SLOT_NOT_AVAILABLE');

  const back = (
    <Anchor component={Link} to="/doctor/agenda" size="sm">
      <DirIcon>
        <IconChevronLeft size={14} aria-hidden />
      </DirIcon>{' '}
      {t('add.back')}
    </Anchor>
  );

  if (offerings.isLoading || types.isLoading) {
    return (
      <Container size="lg" py="lg" w="100%">
        <Stack gap="md" aria-busy="true" aria-label={t('add.loading')}>
          <Skeleton height={40} />
          <Skeleton height={240} />
        </Stack>
      </Container>
    );
  }
  if (offerings.error || types.error) {
    return (
      <Container size="lg" py="lg" w="100%">
        <ErrorNotice
          error={offerings.error ?? types.error}
          onRetry={() => {
            void offerings.refetch();
            void types.refetch();
          }}
        />
      </Container>
    );
  }

  const what = (
    <Card withBorder padding="lg">
      <Stack gap="md">
        <Title order={2} fz="h4">
          {t('add.when')}
        </Title>
        {active.length === 0 ? (
          <Alert color="yellow" icon={<IconInfoCircle aria-hidden />}>
            <Text size="sm">{t('add.noOffering')}</Text>
            <Anchor component={Link} to="/doctor/offerings" size="sm">
              {t('add.openOfferings')}
            </Anchor>
          </Alert>
        ) : (
          <>
            <Select
              label={t('add.offering')}
              placeholder={t('add.offeringPick')}
              required
              data={active.map((o) => ({ value: String(o.id), label: tc(`offeringType.${o.type}`) }))}
              value={offeringId === null ? null : String(offeringId)}
              onChange={(v) => {
                setOfferingId(v ? Number(v) : null);
                setStartAt(null);
              }}
              allowDeselect={false}
              renderOption={({ option }) => {
                const o = active.find((x) => String(x.id) === option.value);
                return o ? <OfferingBadge type={o.type} /> : option.label;
              }}
            />
            {activeTypes.length > 0 && (
              <Select
                label={t('add.type')}
                description={t('add.typeHelp')}
                data={activeTypes.map((x) => ({ value: String(x.id), label: `${x.name} · ${t('minutes', { count: x.durationMinutes })}` }))}
                value={typeId === null ? null : String(typeId)}
                onChange={(v) => {
                  setTypeId(v ? Number(v) : null);
                  setStartAt(null);
                }}
                clearable
                placeholder={t('add.typeNone')}
              />
            )}
            {offerings.data?.bookingMode === 'PHONE_ONLY' && (
              <Alert color="blue" icon={<IconInfoCircle aria-hidden />}>
                {t('add.phoneOnly')}
              </Alert>
            )}
            {slotRefused && (
              <Alert color="yellow" role="alert">
                {t('add.slotTaken')}
              </Alert>
            )}
            {source && (
              <SlotPicker
                source={source}
                visibleDays={wide ? 7 : 4}
                columns={wide ? 4 : 3}
                selectedStart={startAt}
                onSelect={(s) => {
                  setStartAt(s);
                  key.renew();
                }}
              />
            )}
            {startAt && (
              <Text size="sm" fw={500}>
                {t('add.chosen')} <Ltr>{formatDayTime(i18n.language, startAt)}</Ltr>
              </Text>
            )}
          </>
        )}
      </Stack>
    </Card>
  );

  const who = (
    <Card withBorder padding="lg">
      <Stack gap="md">
        <div>
          <Title order={2} fz="h4">
            {t('add.patient')}
          </Title>
          <Text size="sm" c="dimmed">
            {t('add.patientHelp')}
          </Text>
        </div>
        <Group grow align="flex-start" wrap={wide ? 'nowrap' : 'wrap'}>
          <TextInput
            label={t('add.firstName')}
            required
            maxLength={60}
            autoComplete="off"
            value={patient.firstName}
            onChange={(e) => set('firstName', e.currentTarget.value)}
            error={errors.firstName}
          />
          <TextInput
            label={t('add.familyName')}
            required
            maxLength={60}
            autoComplete="off"
            value={patient.familyName}
            onChange={(e) => set('familyName', e.currentTarget.value)}
            error={errors.familyName}
          />
        </Group>
        <TextInput
          label={t('add.phone')}
          description={t('add.phoneHelp')}
          inputWrapperOrder={['label', 'input', 'description', 'error']}
          type="tel"
          inputMode="tel"
          dir="ltr"
          maxLength={20}
          value={patient.phone}
          onChange={(e) => set('phone', e.currentTarget.value)}
          error={errors.phone}
        />
        <TextInput
          label={t('add.email')}
          description={t('add.emailHelp')}
          inputWrapperOrder={['label', 'input', 'description', 'error']}
          type="email"
          dir="ltr"
          maxLength={254}
          value={patient.email}
          onChange={(e) => set('email', e.currentTarget.value)}
          error={errors.email}
        />
        {home && (
          <Textarea
            label={t('add.address')}
            required
            autosize
            minRows={2}
            maxLength={200}
            value={patient.address}
            onChange={(e) => set('address', e.currentTarget.value)}
            error={errors.address}
          />
        )}
        <Text size="xs" c="dimmed">
          {t('add.notifyNote')}
        </Text>
        {create.error && !fieldPlaced && !slotRefused ? <ErrorNotice error={create.error} /> : null}
        <Group justify="flex-end" gap="sm">
          <Button variant="default" component={Link} to="/doctor/agenda" style={{ minHeight: 'var(--touch-target)' }}>
            {t('add.cancel')}
          </Button>
          <Button onClick={submit} loading={create.isPending} disabled={!startAt || offeringId === null} style={{ minHeight: 'var(--touch-target)' }}>
            {t('add.submit')}
          </Button>
        </Group>
      </Stack>
    </Card>
  );

  return (
    <Container size="lg" py="lg" w="100%">
      <Stack gap="md">
        {back}
        <Title order={1} fz="h2">
          {t('add.title')}
        </Title>
        <Grid gap="lg">
          <Grid.Col span={{ base: 12, md: 7 }}>{what}</Grid.Col>
          <Grid.Col span={{ base: 12, md: 5 }}>{who}</Grid.Col>
        </Grid>
      </Stack>
    </Container>
  );
}
