import { useEffect, useState } from 'react';
import {
  Accordion,
  Alert,
  Anchor,
  Button,
  Card,
  Container,
  Grid,
  Group,
  NumberInput,
  Select,
  Skeleton,
  Stack,
  Text,
  Title,
} from '@mantine/core';
import { IconChevronLeft, IconChevronRight, IconInfoCircle } from '@tabler/icons-react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { FEATURES } from '../../../shared/lib/features';
import {
  useCreateOffering,
  useOffering,
  usePolicies,
  useUpdateOffering,
  type CancellationWindowHours,
  type CoverageArea,
  type ModificationPolicy,
  type Offering,
  type OfferingUpdate,
  type Policies,
} from '../api/offerings';
import { LocationPicker, emptyLocation, type LocationValue } from '../components/LocationPicker';
import { CoverageAreasField } from '../components/CoverageAreasField';
import { ApiError } from '../../../shared/api/errors';
import { BlockedNotice } from '../../../shared/ui/BlockedNotice';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { NotFoundPage } from '../../../shared/ui/SystemPages';
import { OFFERING_TYPES, OfferingBadge, type OfferingType } from '../../../shared/ui/OfferingBadge';
import { useIsWide } from '../../../shared/lib/useIsWide';
import classes from './OfferingEditPage.module.css';

type Overrides = {
  slotLength: string;
  price: number | string;
  cancellationWindow: string;
  modificationPolicy: string;
};

type LocationErrors = Partial<Record<'addressLine' | 'wilayaCode' | 'communeCode' | 'point', string>>;

const NEEDS_LOCATION: OfferingType[] = ['CABINET', 'CLINIC'];

function initialOverrides(o: Offering | undefined): Overrides {
  return {
    slotLength: o?.slotLength.override != null ? String(o.slotLength.override) : '',
    price: o?.price.override ?? '',
    cancellationWindow: o?.cancellationWindow.override != null ? String(o.cancellationWindow.override) : '',
    modificationPolicy: o?.modificationPolicy.override ?? '',
  };
}

function initialLocation(o: Offering | undefined): LocationValue {
  if (!o?.location) return emptyLocation;
  return {
    addressLine: o.location.addressLine,
    wilayaCode: o.location.wilayaCode,
    communeCode: o.location.communeCode,
    lat: o.location.point.lat,
    lng: o.location.point.lng,
  };
}

/** The form, rendered once the offering (or the new type) and the policies are known. */
function OfferingForm({ type, offering, policies }: { type: OfferingType; offering?: Offering; policies: Policies }) {
  const { t } = useTranslation('doctorProfile');
  const { t: tc } = useTranslation();
  const navigate = useNavigate();
  const wide = useIsWide();
  const create = useCreateOffering();
  const update = useUpdateOffering(offering?.id ?? 0);
  const mutation = offering ? update : create;

  const [location, setLocation] = useState<LocationValue>(() => initialLocation(offering));
  const [areas, setAreas] = useState<CoverageArea[]>(() => offering?.coverageAreas ?? []);
  const [ov, setOv] = useState<Overrides>(() => initialOverrides(offering));
  const [locErrors, setLocErrors] = useState<LocationErrors>({});
  const [areasError, setAreasError] = useState<string | undefined>();
  const [priceError, setPriceError] = useState<string | undefined>();

  // "Default (…)": the doctor's own value is what an empty override inherits (BR-37).
  const inherited = {
    slotLength: offering?.slotLength.source !== 'OFFERING' && offering ? offering.slotLength.effective : policies.defaultSlotLengthMinutes,
    price: policies.defaultPrice,
    cancellationWindow: policies.cancellationWindowHours,
    modificationPolicy: policies.modificationPolicy,
  };
  const policyLabel = (p: ModificationPolicy) => t(`overrides.policy.${p}`);

  // Server field errors (CMP-11): the location fields come back as location.<field>.
  useEffect(() => {
    const e = mutation.error;
    if (!(e instanceof ApiError)) return;
    const next: LocationErrors = {};
    for (const fe of e.fieldErrors) {
      const msg = tc(`fieldErrors.${fe.code}`, { defaultValue: tc('fieldErrors.unknown') });
      if (fe.field.startsWith('location.point') || fe.field === 'location') next.point = msg;
      else if (fe.field === 'location.addressLine') next.addressLine = msg;
      else if (fe.field === 'location.wilayaCode') next.wilayaCode = msg;
      else if (fe.field === 'location.communeCode') next.communeCode = msg;
      else if (fe.field.startsWith('coverageAreas')) setAreasError(msg);
      else if (fe.field === 'price') setPriceError(msg);
    }
    setLocErrors(next);
  }, [mutation.error, tc]);

  const validate = () => {
    let ok = true;
    if (NEEDS_LOCATION.includes(type)) {
      const e: LocationErrors = {};
      if (!location.addressLine.trim()) e.addressLine = tc('fieldErrors.REQUIRED');
      if (!location.wilayaCode) e.wilayaCode = tc('fieldErrors.REQUIRED');
      if (!location.communeCode) e.communeCode = tc('fieldErrors.REQUIRED');
      if (location.lat === null || location.lng === null) e.point = t('location.placePin');
      setLocErrors(e);
      ok = Object.keys(e).length === 0;
    }
    if (type === 'HOME' && areas.length === 0) {
      setAreasError(t('coverage.required'));
      ok = false;
    } else setAreasError(undefined);
    const price = !FEATURES.offeringOverrides || ov.price === '' ? null : Number(ov.price);
    if (price !== null && (!Number.isInteger(price) || price < 0 || price > 1_000_000)) {
      setPriceError(tc('fieldErrors.OUT_OF_RANGE'));
      ok = false;
    } else setPriceError(undefined);
    return ok;
  };

  const save = () => {
    if (!validate()) {
      setTimeout(() => document.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus(), 0);
      return;
    }
    // Every field is sent, null when empty (conventions CV-02).
    const body: OfferingUpdate = {
      location: NEEDS_LOCATION.includes(type)
        ? {
            addressLine: location.addressLine.trim(),
            wilayaCode: location.wilayaCode,
            communeCode: location.communeCode,
            point: { lat: location.lat!, lng: location.lng! },
          }
        : null,
      coverageAreas: type === 'HOME' ? areas : null,
      // Deferred: without the overrides the offering inherits every practice default (null).
      ...(FEATURES.offeringOverrides
        ? {
            slotLengthMinutes: ov.slotLength ? Number(ov.slotLength) : null,
            price: ov.price === '' ? null : Number(ov.price),
            cancellationWindowHours: ov.cancellationWindow ? (Number(ov.cancellationWindow) as CancellationWindowHours) : null,
            modificationPolicy: (ov.modificationPolicy || null) as ModificationPolicy | null,
          }
        : { slotLengthMinutes: null, price: null, cancellationWindowHours: null, modificationPolicy: null }),
    };
    const onSuccess = () => navigate('/doctor/offerings', { state: { saved: true } });
    if (offering) update.mutate(body, { onSuccess });
    else create.mutate({ type, ...body }, { onSuccess });
  };

  const err = mutation.error instanceof ApiError ? mutation.error : null;
  const slotBlocked = err?.code === 'SLOT_LENGTH_HAS_APPOINTMENTS';
  const slotBreaks = err?.code === 'SLOT_LENGTH_BREAKS_TYPE';
  const typeExists = err?.code === 'OFFERING_TYPE_EXISTS';
  const fieldErrorsPlaced = !!err && err.code === 'VALIDATION_FAILED' && err.fieldErrors.length > 0;
  const generalError = mutation.error && !slotBlocked && !slotBreaks && !typeExists && !fieldErrorsPlaced ? mutation.error : null;
  const breakingTypes = slotBreaks
    ? ((err!.params.types as { name: string; durationMinutes: number }[] | undefined) ?? []).map((x) => `${x.name} (${x.durationMinutes} min)`).join(', ')
    : '';

  const slotOptions = [
    { value: '', label: t('overrides.default', { value: `${inherited.slotLength} min` }) },
    ...policies.allowed.defaultSlotLengthMinutes.map((m) => ({ value: String(m), label: `${m} min` })),
  ];
  const windowOptions = [
    { value: '', label: t('overrides.default', { value: t('overrides.hours', { count: inherited.cancellationWindow }) }) },
    ...policies.allowed.cancellationWindowHours.map((h) => ({ value: String(h), label: t('overrides.hours', { count: h }) })),
  ];
  const policyOptions = [
    { value: '', label: t('overrides.default', { value: policyLabel(inherited.modificationPolicy) }) },
    ...policies.allowed.modificationPolicy.map((p) => ({ value: p, label: policyLabel(p) })),
  ];

  const overrides = (
    <Stack gap="sm">
      <Text size="sm" c="dimmed">
        {t('overrides.help')}
      </Text>
      <Select
        label={t('overrides.slotLength')}
        data={slotOptions}
        value={ov.slotLength}
        onChange={(v) => setOv({ ...ov, slotLength: v ?? '' })}
        allowDeselect={false}
      />
      {slotBlocked && (
        <BlockedNotice
          message={t('overrides.slotBlocked', { count: Number(err!.params.count ?? 0) })}
          action={t('overrides.slotBlockedAction')}
          agendaDate={(err!.params.firstDate as string | undefined) ?? null}
        />
      )}
      {slotBreaks && (
        <Alert color="red" role="alert">
          <Stack gap={4}>
            <Text size="sm">{t('overrides.slotBreaks', { minutes: Number(err!.params.slotLengthMinutes ?? 0), types: breakingTypes })}</Text>
            <Anchor component={Link} to="/doctor/services" size="sm">
              {t('overrides.openServices')}{' '}
              <DirIcon>
                <IconChevronRight size={14} aria-hidden />
              </DirIcon>
            </Anchor>
          </Stack>
        </Alert>
      )}
      <NumberInput
        label={t('overrides.price')}
        description={t('overrides.priceHelp', {
          value: inherited.price !== null ? `${inherited.price} DA` : t('overrides.none'),
        })}
        inputWrapperOrder={['label', 'input', 'description', 'error']}
        placeholder={inherited.price !== null ? `${inherited.price}` : undefined}
        value={ov.price}
        onChange={(v) => setOv({ ...ov, price: v })}
        min={0}
        max={1_000_000}
        allowDecimal={false}
        allowNegative={false}
        inputMode="numeric"
        rightSection={<Text size="sm" c="dimmed">DA</Text>}
        error={priceError}
        dir="ltr"
      />
      <Select
        label={t('overrides.cancellationWindow')}
        data={windowOptions}
        value={ov.cancellationWindow}
        onChange={(v) => setOv({ ...ov, cancellationWindow: v ?? '' })}
        allowDeselect={false}
      />
      <Select
        label={t('overrides.modificationPolicy')}
        data={policyOptions}
        value={ov.modificationPolicy}
        onChange={(v) => setOv({ ...ov, modificationPolicy: v ?? '' })}
        allowDeselect={false}
      />
      {FEATURES.policiesPage && (
        <Anchor component={Link} to="/doctor/policies" size="sm">
          {t('overrides.changeDefaults')}{' '}
          <DirIcon>
            <IconChevronRight size={14} aria-hidden />
          </DirIcon>
        </Anchor>
      )}
    </Stack>
  );

  const place =
    type === 'VIDEO' ? (
      <Alert color="blue" icon={<IconInfoCircle aria-hidden />}>
        {t('location.videoNote')}
      </Alert>
    ) : type === 'HOME' ? (
      <CoverageAreasField value={areas} onChange={setAreas} error={areasError} />
    ) : (
      <LocationPicker value={location} onChange={setLocation} errors={locErrors} />
    );

  const buttons = (
    <Group justify="flex-end" gap="sm">
      <Button component={Link} to="/doctor/offerings" variant="default" disabled={mutation.isPending} style={{ minHeight: 'var(--touch-target)' }}>
        {t('edit.cancel')}
      </Button>
      <Button onClick={save} loading={mutation.isPending} style={{ minHeight: 'var(--touch-target)' }}>
        {t('edit.save')}
      </Button>
    </Group>
  );

  return (
    <Stack gap="md" className={wide ? undefined : classes.withBar}>
      {typeExists && (
        <Alert color="yellow" role="alert">
          {t('edit.typeExists')}
        </Alert>
      )}
      {wide ? (
        <Grid gap="lg">
          <Grid.Col span={FEATURES.offeringOverrides ? 7 : 12}>
            <Card withBorder padding="lg">
              <Stack gap="sm">
                <Title order={2} fz="h4">
                  {type === 'HOME' ? t('coverage.where') : t('edit.location')}
                </Title>
                {place}
              </Stack>
            </Card>
          </Grid.Col>
          {FEATURES.offeringOverrides && (
            <Grid.Col span={5}>
              <Card withBorder padding="lg">
                <Stack gap="sm">
                  <Title order={2} fz="h4">
                    {t('overrides.title')}
                  </Title>
                  {overrides}
                </Stack>
              </Card>
            </Grid.Col>
          )}
        </Grid>
      ) : (
        <>
          <Card withBorder padding="md">
            <Stack gap="sm">
              <Title order={2} fz="h4">
                {type === 'HOME' ? t('coverage.where') : t('edit.location')}
              </Title>
              {place}
            </Stack>
          </Card>
          {FEATURES.offeringOverrides && (
            <Accordion variant="contained" defaultValue={type === 'HOME' ? null : 'overrides'}>
              <Accordion.Item value="overrides">
                <Accordion.Control>{t('overrides.title')}</Accordion.Control>
                <Accordion.Panel>{overrides}</Accordion.Panel>
              </Accordion.Item>
            </Accordion>
          )}
        </>
      )}
      {generalError ? <ErrorNotice error={generalError} /> : null}
      {err?.code === 'VALIDATION_FAILED' && fieldErrorsPlaced && (
        <Alert color="red" role="alert">
          {t('edit.checkFields')}
        </Alert>
      )}
      {wide ? buttons : <div className={classes.bar}>{buttons}</div>}
    </Stack>
  );
}

/** DOC-06: offering edit, /doctor/offerings/:id or /doctor/offerings/new?type=. The type is fixed (one offering per type). */
export default function OfferingEditPage() {
  const { t } = useTranslation('doctorProfile');
  const { id: rawId } = useParams();
  const [sp] = useSearchParams();
  const isNew = rawId === 'new';
  const id = isNew ? undefined : Number(rawId);
  const newType = sp.get('type') as OfferingType | null;
  const offering = useOffering(!isNew && Number.isInteger(id) && id! > 0 ? id : undefined);
  const policies = usePolicies();

  if (isNew ? !newType || !OFFERING_TYPES.includes(newType) : !Number.isInteger(id) || id! <= 0) return <NotFoundPage />;
  if (offering.error instanceof ApiError && offering.error.status === 404) return <NotFoundPage />;

  const type = isNew ? newType! : offering.data?.type;
  const loading = policies.isLoading || (!isNew && offering.isLoading);
  const error = policies.error ?? (!isNew ? offering.error : null);

  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        <Anchor component={Link} to="/doctor/offerings" size="sm">
          <DirIcon>
            <IconChevronLeft size={14} aria-hidden />
          </DirIcon>{' '}
          {t('offerings.title')}
        </Anchor>
        <Group gap="sm">
          <Title order={1} fz="h2">
            {isNew ? t('edit.newTitle') : t('edit.title')}
          </Title>
          {type && <OfferingBadge type={type} />}
        </Group>
        {loading ? (
          <Stack gap="md" aria-busy="true" aria-label={t('loading')}>
            <Skeleton height={260} />
            <Skeleton height={200} />
          </Stack>
        ) : error || !policies.data || !type ? (
          <ErrorNotice error={error} onRetry={() => (policies.error ? void policies.refetch() : void offering.refetch())} />
        ) : !isNew && offering.data && !offering.data.active ? (
          <Alert color="gray">
            {t('edit.inactive')}{' '}
            <Anchor component={Link} to="/doctor/offerings">
              {t('offerings.title')}
            </Anchor>
          </Alert>
        ) : (
          <OfferingForm key={offering.data?.id ?? `new-${type}`} type={type} offering={offering.data} policies={policies.data} />
        )}
      </Stack>
    </Container>
  );
}
