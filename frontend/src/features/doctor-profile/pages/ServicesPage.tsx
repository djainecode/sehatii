import { useMemo, useState } from 'react';
import {
  Alert,
  Anchor,
  Button,
  Card,
  Checkbox,
  CloseButton,
  Container,
  Grid,
  Group,
  Paper,
  Select,
  Skeleton,
  Stack,
  Switch,
  Text,
  TextInput,
  Title,
} from '@mantine/core';
import { IconInfoCircle, IconPlus } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import {
  useConsultationTypes,
  useDismissSpecialtyNotice,
  usePracticeServices,
  useSaveServices,
  useSetTypeActive,
  type ConsultationType,
  type PracticeServices,
} from '../api/services';
import { useOfferings, type Offering } from '../api/offerings';
import { ConsultationTypeSheet } from '../components/ConsultationTypeSheet';
import { useSpecialties } from '../../search/api/reference';
import { ApiError } from '../../../shared/api/errors';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { useSavedToast } from '../../../shared/ui/SavedToast';
import { Ltr } from '../../../shared/ui/Ltr';
import { FEATURES } from '../../../shared/lib/features';

const SHOWN_ROWS = 5;
const LABEL_MAX = 60;
const LABELS_MAX = 20;

type Label = { id: number | null; text: string; catalogCode: string | null };

/** DOC-07 A: the catalog checklist of my specialty and my own labels. The whole section saves at once. */
function ServicesCard({ data }: { data: PracticeServices }) {
  const { t } = useTranslation('doctorProfile');
  const { t: tu } = useTranslation('practiceUi');
  const save = useSaveServices();
  const dismiss = useDismissSpecialtyNotice();
  const specialties = useSpecialties();
  const toast = useSavedToast();
  const [selected, setSelected] = useState<string[]>(() => data.catalog.filter((c) => c.selected).map((c) => c.code));
  const [labels, setLabels] = useState<Label[]>(() => data.customLabels.map((l) => ({ id: l.id, text: l.text, catalogCode: l.catalogCode })));
  const [showAll, setShowAll] = useState(false);
  const [newText, setNewText] = useState('');
  const [newCode, setNewCode] = useState<string>('');
  const specialtyLabel = specialties.data?.find((s) => s.code === data.specialtyCode)?.label ?? data.specialtyCode;
  const rows = showAll ? data.catalog : data.catalog.slice(0, SHOWN_ROWS);
  const catalogOptions = [
    { value: '', label: t('services.unlisted') },
    ...data.catalog.map((c) => ({ value: c.code, label: `${t('services.sameAs')} ${c.label}` })),
  ];

  const addLabel = () => {
    const text = newText.trim();
    if (!text || labels.length >= LABELS_MAX) return;
    setLabels([...labels, { id: null, text, catalogCode: newCode || null }]);
    setNewText('');
    setNewCode('');
  };

  const onSave = () =>
    save.mutate(
      {
        selectedServiceCodes: selected,
        // Deferred: the server takes no own labels until they ship.
        customLabels: FEATURES.customServiceLabels ? labels.map((l) => ({ id: l.id, text: l.text, catalogCode: l.catalogCode })) : [],
      },
      {
        onSuccess: (fresh) => {
          setLabels(fresh.customLabels.map((l) => ({ id: l.id, text: l.text, catalogCode: l.catalogCode })));
          toast.show(tu('saved'));
        },
      },
    );

  const labelText = (l: Label) => {
    const same = data.catalog.find((c) => c.code === l.catalogCode);
    return same ? `${l.text} · ${t('services.sameAs')} ${same.label}` : `${l.text} · ${t('services.unlistedShort')}`;
  };

  return (
    <Card withBorder padding="lg">
      <Stack gap="sm">
        {data.specialtyChangeNotice && (
          <Alert
            color="blue"
            icon={<IconInfoCircle aria-hidden />}
            withCloseButton
            closeButtonLabel={t('services.dismiss')}
            onClose={() => dismiss.mutate()}
          >
            {t('services.specialtyChanged', {
              removed: data.specialtyChangeNotice.removedServices,
              unlisted: data.specialtyChangeNotice.unlistedLabels,
            })}
          </Alert>
        )}
        <Title order={2} fz="h4">
          {t('services.title', { specialty: specialtyLabel })}
        </Title>
        <Text size="sm" c="dimmed">
          {t('services.help')}
        </Text>

        {data.catalog.length === 0 ? (
          <Text size="sm">{t('services.emptyCatalog')}</Text>
        ) : (
          <Checkbox.Group value={selected} onChange={setSelected} label={t('services.offer')}>
            <Stack gap="xs" mt="xs">
              {rows.map((c) => (
                <Checkbox key={c.code} value={c.code} label={c.label} styles={{ body: { minHeight: 'var(--touch-target)', alignItems: 'center' } }} />
              ))}
            </Stack>
          </Checkbox.Group>
        )}
        {data.catalog.length > SHOWN_ROWS && (
          <Anchor component="button" type="button" size="sm" onClick={() => setShowAll((s) => !s)} style={{ alignSelf: 'flex-start' }}>
            {showAll ? t('services.showLess') : t('services.showAll', { count: data.catalog.length })}
          </Anchor>
        )}

        {FEATURES.customServiceLabels && (
          <>
            <Title order={3} fz="h5" mt="sm">
              {t('services.ownTitle')}
            </Title>
            <Grid gap="sm" align="flex-end">
              <Grid.Col span={{ base: 12, sm: 6 }}>
                <TextInput label={t('services.label')} maxLength={LABEL_MAX} value={newText} onChange={(e) => setNewText(e.currentTarget.value)} />
              </Grid.Col>
              <Grid.Col span={{ base: 12, sm: 6 }}>
                <Select
                  label={t('services.searchAs')}
                  data={catalogOptions}
                  value={newCode}
                  onChange={(v) => setNewCode(v ?? '')}
                  allowDeselect={false}
                />
              </Grid.Col>
            </Grid>
            <Text size="xs" c="dimmed">
              {t('services.sameAsHelp')}
            </Text>
            <Button
              variant="light"
              leftSection={<IconPlus size={16} aria-hidden />}
              disabled={!newText.trim() || labels.length >= LABELS_MAX}
              onClick={addLabel}
              style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}
            >
              {t('services.addLabel')}
            </Button>
            {labels.length > 0 && (
              <Group gap="xs">
                {labels.map((l, i) => (
                  <Paper key={`${l.id ?? 'new'}-${i}`} withBorder radius="xl" px="sm" py={4}>
                    <Group gap={4} wrap="nowrap">
                      <Text size="sm">{labelText(l)}</Text>
                      <CloseButton size="sm" aria-label={t('services.removeLabel', { label: l.text })} onClick={() => setLabels(labels.filter((_, j) => j !== i))} />
                    </Group>
                  </Paper>
                ))}
              </Group>
            )}
            <Text size="xs" c="dimmed">
              {t('services.unlistedNote')}
            </Text>
          </>
        )}

        {save.error ? <ErrorNotice error={save.error} /> : null}
        <Button onClick={onSave} loading={save.isPending} style={{ alignSelf: 'flex-end', minHeight: 'var(--touch-target)' }}>
          {t('services.save')}
        </Button>
      </Stack>
      {toast.node}
    </Card>
  );
}

/** One type card: name, duration and own price, the effective price hint, the active switch and Edit. */
function TypeCard({ type, offerings, onEdit }: { type: ConsultationType; offerings: Offering[]; onEdit: () => void }) {
  const { t } = useTranslation('doctorProfile');
  const { t: tu } = useTranslation('practiceUi');
  const setActive = useSetTypeActive();
  const refusal = setActive.error instanceof ApiError && setActive.error.code === 'TYPE_DURATION_NOT_MULTIPLE' ? setActive.error : null;
  const noPrice = type.price === null && type.effectivePrices.every((p) => p.amount === null);
  const inherited = type.price === null ? type.effectivePrices.filter((p) => p.amount !== null) : [];
  const offeringName = (id: number) => {
    const o = offerings.find((x) => x.id === id);
    return o ? tu(`offering.${o.type}`) : '';
  };

  return (
    <Paper withBorder p="md" radius="md" style={type.active ? undefined : { borderStyle: 'dashed' }}>
      <Stack gap={6}>
        <Group justify="space-between" wrap="nowrap" align="flex-start">
          <Stack gap={2} style={{ minWidth: 0 }}>
            <Text fw={600} c={type.active ? undefined : 'dimmed'}>
              {type.name}
            </Text>
            <Text size="sm">
              <Ltr>{`${type.durationMinutes} min`}</Ltr> · {type.price !== null ? <Ltr>{`${type.price} DA`}</Ltr> : t('types.noOwnPrice')}
            </Text>
            {noPrice && (
              <Text size="xs" c="dimmed">
                {t('types.noPriceShown')}
              </Text>
            )}
            {inherited.length > 0 && (
              <Text size="xs" c="dimmed">
                {inherited.map((p) => `${offeringName(p.offeringId)} ${p.amount} DA`).join(' · ')}
              </Text>
            )}
          </Stack>
          <Button variant="default" size="xs" onClick={onEdit} style={{ minHeight: 'var(--touch-target)' }}>
            {t('types.edit')}
          </Button>
        </Group>
        <Switch
          checked={type.active}
          disabled={setActive.isPending}
          onChange={(e) => setActive.mutate({ typeId: type.id, active: e.currentTarget.checked })}
          label={t('types.active')}
        />
        {refusal && (
          <Alert color="red" role="alert">
            {t('types.cannotReactivate', {
              offering: tu(`offering.${String(refusal.params.offeringType ?? '')}`),
              slot: Number(refusal.params.slotLengthMinutes ?? 0),
            })}
          </Alert>
        )}
        {setActive.error && !refusal ? <ErrorNotice error={setActive.error} /> : null}
      </Stack>
    </Paper>
  );
}

/** DOC-07: services and consultation types, /doctor/services. */
export default function ServicesPage() {
  const { t } = useTranslation('doctorProfile');
  const { t: tu } = useTranslation('practiceUi');
  const services = usePracticeServices();
  const types = useConsultationTypes();
  const offerings = useOfferings();
  const toast = useSavedToast();
  const [sheet, setSheet] = useState<{ open: boolean; type: ConsultationType | null }>({ open: false, type: null });

  const activeOfferings = useMemo(() => (offerings.data?.items ?? []).filter((o) => o.active), [offerings.data]);
  const step = types.data?.allowedDurationStepMinutes ?? 5;
  const stepList = activeOfferings.map((o) => `${tu(`offering.${o.type}`)} ${o.slotLength.effective}`).join(', ');

  const loading = (
    <Stack gap="sm" aria-busy="true" aria-label={t('loading')}>
      {[0, 1, 2, 3].map((i) => (
        <Skeleton key={i} height={36} />
      ))}
    </Stack>
  );

  const servicesCard = services.isLoading ? (
    <Card withBorder padding="lg">{loading}</Card>
  ) : services.error || !services.data ? (
    <ErrorNotice error={services.error} onRetry={() => void services.refetch()} />
  ) : (
    <ServicesCard key={JSON.stringify(services.data.customLabels.map((l) => l.id))} data={services.data} />
  );

  const typesCard = (
    <Card withBorder padding="lg">
      <Stack gap="sm">
        <Title order={2} fz="h4">
          {t('types.title')}
        </Title>
        <Text size="sm" c="dimmed">
          {t('types.help')}
        </Text>
        {types.isLoading ? (
          loading
        ) : types.error || !types.data ? (
          <ErrorNotice error={types.error} onRetry={() => void types.refetch()} />
        ) : (
          <>
            <Alert color="blue" icon={<IconInfoCircle aria-hidden />}>
              {t('types.step', { step })}
              {stepList && (
                <>
                  {' '}
                  (<Ltr>{stepList}</Ltr>)
                </>
              )}
            </Alert>
            {types.data.items.length === 0 ? (
              <Text size="sm">{t('types.empty', { step })}</Text>
            ) : (
              types.data.items.map((ty) => <TypeCard key={ty.id} type={ty} offerings={activeOfferings} onEdit={() => setSheet({ open: true, type: ty })} />)
            )}
            <Button
              variant="light"
              leftSection={<IconPlus size={16} aria-hidden />}
              onClick={() => setSheet({ open: true, type: null })}
              style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}
            >
              {t('types.add')}
            </Button>
            <Text size="xs" c="dimmed">
              {t('types.priceRule')}
            </Text>
          </>
        )}
      </Stack>
    </Card>
  );

  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        <Title order={1} fz="h2">
          {t('services.pageTitle')}
        </Title>
        <Grid gap="lg">
          <Grid.Col span={{ base: 12, md: 6 }}>{servicesCard}</Grid.Col>
          <Grid.Col span={{ base: 12, md: 6 }}>{typesCard}</Grid.Col>
        </Grid>
      </Stack>
      <ConsultationTypeSheet
        opened={sheet.open}
        type={sheet.type}
        step={step}
        onClose={() => setSheet({ open: false, type: sheet.type })}
        onSaved={() => {
          setSheet({ open: false, type: null });
          toast.show(tu('saved'));
        }}
      />
      {toast.node}
    </Container>
  );
}
