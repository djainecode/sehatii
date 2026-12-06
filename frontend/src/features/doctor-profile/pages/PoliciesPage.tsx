import { useState, type ReactNode } from 'react';
import {
  Alert,
  Anchor,
  Button,
  Card,
  Checkbox,
  Container,
  Fieldset,
  Group,
  NumberInput,
  Radio,
  Select,
  SimpleGrid,
  Skeleton,
  Stack,
  Text,
  Title,
} from '@mantine/core';
import { IconAlertTriangle, IconChevronRight, IconInfoCircle } from '@tabler/icons-react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { usePolicies, type Policies } from '../api/offerings';
import { useSavePolicySection, useSwitchBookingMode, type ModeSwitchResult, type PolicySection } from '../api/policies';
import { ApiError } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';
import { BlockedNotice } from '../../../shared/ui/BlockedNotice';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { useSavedToast } from '../../../shared/ui/SavedToast';
import { FEATURES } from '../../../shared/lib/features';

type Channel = components['schemas']['Channel'];
type OfferingType = components['schemas']['OfferingType'];

const same = <T,>(a: T, b: T) => JSON.stringify(a) === JSON.stringify(b);

/** One DOC-08 card: its own fields, its own Save, its own refusal. */
function SectionCard({
  title,
  help,
  children,
  dirty,
  pending,
  error,
  onSave,
  blocked,
}: {
  title: string;
  help?: string;
  children: ReactNode;
  dirty: boolean;
  pending: boolean;
  error: unknown;
  onSave: () => void;
  blocked?: ReactNode;
}) {
  const { t } = useTranslation('doctorPolicies');
  return (
    <Card withBorder padding="lg">
      <Stack gap="sm">
        <div>
          <Title order={2} fz="h4">
            {title}
          </Title>
          {help && (
            <Text size="sm" c="dimmed">
              {help}
            </Text>
          )}
        </div>
        {/* Deferred (V1-D): the stored values show, disabled, until editing ships. */}
        <Fieldset variant="unstyled" disabled={!FEATURES.policyEditing}>
          <Stack gap="sm">{children}</Stack>
        </Fieldset>
        {blocked ?? (error ? <ErrorNotice error={error} /> : null)}
        {FEATURES.policyEditing && (
          <Group justify="flex-end">
            <Button onClick={onSave} loading={pending} disabled={!dirty} style={{ minHeight: 'var(--touch-target)' }}>
              {t('save')}
            </Button>
          </Group>
        )}
      </Stack>
    </Card>
  );
}

/** Saves one section and remembers which one, so only that card shows the pending state and the refusal. */
function useSection() {
  const { t } = useTranslation('practiceUi');
  const save = useSavePolicySection();
  const toast = useSavedToast();
  const [current, setCurrent] = useState<PolicySection['section'] | null>(null);
  return {
    toast,
    run: (s: PolicySection) => {
      setCurrent(s.section);
      save.mutate(s, { onSuccess: () => toast.show(t('saved')) });
    },
    pending: (section: PolicySection['section']) => save.isPending && current === section,
    error: (section: PolicySection['section']) => (current === section ? save.error : null),
  };
}

function BookingModeCard({ policies }: { policies: Policies }) {
  const { t } = useTranslation('doctorPolicies');
  const { t: tu } = useTranslation('practiceUi');
  const switchMode = useSwitchBookingMode();
  const toast = useSavedToast();
  const [left, setLeft] = useState<ModeSwitchResult['offeringsWithoutWindow']>([]);
  const target = policies.bookingMode === 'PHONE_ONLY' ? 'APPOINTMENTS' : 'PHONE_ONLY';
  const e = switchMode.error instanceof ApiError ? switchMode.error : null;

  let refusal: ReactNode = null;
  if (e?.code === 'MODE_SWITCH_BLOCKED') {
    const count = Number(e.params.count) || 0;
    refusal = (
      <BlockedNotice
        message={t('mode.blocked', { count })}
        action={t('mode.blockedAction')}
        agendaDate={(e.params.firstDate as string | undefined) ?? null}
      />
    );
  } else if (e?.code === 'PUBLIC_PHONE_REQUIRED') {
    refusal = (
      <Alert color="yellow" icon={<IconAlertTriangle aria-hidden />} role="alert">
        <Stack gap={4}>
          <Text size="sm">{t('mode.phoneRequired')}</Text>
          <Anchor component={Link} to="/doctor/profile" size="sm" fw={500}>
            {t('mode.openProfile')}{' '}
            <DirIcon>
              <IconChevronRight size={14} aria-hidden />
            </DirIcon>
          </Anchor>
        </Stack>
      </Alert>
    );
  } else if (switchMode.error) {
    refusal = <ErrorNotice error={switchMode.error} />;
  }

  return (
    <Card withBorder padding="lg">
      <Stack gap="sm">
        <div>
          <Title order={2} fz="h4">
            {t('mode.title')}
          </Title>
          <Text size="sm" c="dimmed">
            {t('mode.help')}
          </Text>
        </div>
        <Text>
          {t('mode.current')} <Text span fw={700}>{t(`mode.value.${policies.bookingMode}`)}</Text>
        </Text>
        <Text size="sm" c="dimmed">
          {t(`mode.explain.${policies.bookingMode}`)}
        </Text>
        {left.length > 0 && (
          <Alert color="yellow" icon={<IconAlertTriangle aria-hidden />}>
            <Stack gap={4}>
              <Text size="sm">
                {t('mode.withoutWindow', { offerings: left.map((o) => tu(`offering.${o.type as OfferingType}`)).join(', ') })}
              </Text>
              <Anchor component={Link} to="/doctor/schedule" size="sm" fw={500}>
                {t('mode.openSchedule')}{' '}
                <DirIcon>
                  <IconChevronRight size={14} aria-hidden />
                </DirIcon>
              </Anchor>
            </Stack>
          </Alert>
        )}
        {refusal}
        {FEATURES.bookingModeSwitch && (
          <Group justify="flex-end">
            <Button
              variant="light"
              loading={switchMode.isPending}
              onClick={() =>
                switchMode.mutate(target, {
                  onSuccess: (r) => {
                    setLeft(r.offeringsWithoutWindow);
                    toast.show(tu('saved'));
                  },
                })
              }
              style={{ minHeight: 'var(--touch-target)' }}
            >
              {t(`mode.switchTo.${target}`)}
            </Button>
          </Group>
        )}
      </Stack>
      {toast.node}
    </Card>
  );
}

function PolicyCards({ policies }: { policies: Policies }) {
  const { t } = useTranslation('doctorPolicies');
  const section = useSection();
  const d = policies.platformDefaults;
  const a = policies.allowed;
  /** "(default)" marks the platform's value (RV-08). */
  const mark = (label: string, isDefault: boolean) => (isDefault ? `${label} ${t('defaultMark')}` : label);

  // Cancellation and changes
  const [cancel, setCancel] = useState({ cancellationWindowHours: policies.cancellationWindowHours, modificationPolicy: policies.modificationPolicy });
  // Calendar
  const [calendar, setCalendar] = useState({ horizonWeeks: policies.horizonWeeks, defaultSlotLengthMinutes: policies.defaultSlotLengthMinutes });
  // Patients
  const [minimumLevel, setMinimumLevel] = useState(policies.minimumLevel);
  // Prices
  const [prices, setPrices] = useState({ defaultPrice: policies.defaultPrice, priceVisibility: policies.priceVisibility });
  // Exposure
  const [exposure, setExposure] = useState(policies.profileExposure);
  // Channels
  const [channels, setChannels] = useState<Channel[]>(policies.allowedChannels);

  const calendarError = section.error('calendar');
  const slotBlocked =
    calendarError instanceof ApiError && calendarError.code === 'DEFAULT_SLOT_LENGTH_BLOCKED' ? (
      <BlockedNotice
        message={t('calendar.slotBlocked')}
        action={t('calendar.slotBlockedAction')}
        agendaDate={
          ((calendarError.params.offerings as { firstDate?: string }[] | undefined) ?? []).map((o) => o.firstDate).find(Boolean) ?? null
        }
      />
    ) : undefined;

  return (
    <>
      <SimpleGrid cols={{ base: 1, md: 2 }} spacing="lg">
        <SectionCard
          title={t('cancellation.title')}
          help={t('cancellation.help')}
          dirty={!same(cancel, { cancellationWindowHours: policies.cancellationWindowHours, modificationPolicy: policies.modificationPolicy })}
          pending={section.pending('cancellation')}
          error={section.error('cancellation')}
          onSave={() => section.run({ section: 'cancellation', body: cancel })}
        >
          <Select
            label={t('cancellation.window')}
            description={t('cancellation.windowHelp')}
            data={a.cancellationWindowHours.map((h) => ({ value: String(h), label: mark(t('hours', { count: h }), h === d.cancellationWindowHours) }))}
            value={String(cancel.cancellationWindowHours)}
            onChange={(v) => v && setCancel({ ...cancel, cancellationWindowHours: Number(v) as Policies['cancellationWindowHours'] })}
            allowDeselect={false}
          />
          <Radio.Group
            label={t('cancellation.modification')}
            value={cancel.modificationPolicy}
            onChange={(v) => setCancel({ ...cancel, modificationPolicy: v as Policies['modificationPolicy'] })}
          >
            <Stack gap="xs" mt={6}>
              {a.modificationPolicy.map((m) => (
                <Radio key={m} value={m} label={mark(t(`cancellation.mod.${m}`), m === d.modificationPolicy)} description={t(`cancellation.modHelp.${m}`)} />
              ))}
            </Stack>
          </Radio.Group>
        </SectionCard>

        <SectionCard
          title={t('calendar.title')}
          help={t('calendar.help')}
          dirty={!same(calendar, { horizonWeeks: policies.horizonWeeks, defaultSlotLengthMinutes: policies.defaultSlotLengthMinutes })}
          pending={section.pending('calendar')}
          error={calendarError}
          blocked={slotBlocked}
          onSave={() => section.run({ section: 'calendar', body: calendar })}
        >
          <Select
            label={t('calendar.horizon')}
            description={t('calendar.horizonHelp')}
            data={a.horizonWeeks.map((w) => ({ value: String(w), label: mark(t('weeks', { count: w }), w === d.horizonWeeks) }))}
            value={String(calendar.horizonWeeks)}
            onChange={(v) => v && setCalendar({ ...calendar, horizonWeeks: Number(v) })}
            allowDeselect={false}
          />
          <Select
            label={t('calendar.slotLength')}
            description={t('calendar.slotLengthHelp')}
            data={a.defaultSlotLengthMinutes.map((m) => ({ value: String(m), label: mark(t('minutes', { count: m }), m === d.defaultSlotLengthMinutes) }))}
            value={String(calendar.defaultSlotLengthMinutes)}
            onChange={(v) => v && setCalendar({ ...calendar, defaultSlotLengthMinutes: Number(v) })}
            allowDeselect={false}
          />
        </SectionCard>

        <SectionCard
          title={t('patients.title')}
          help={t('patients.help')}
          dirty={minimumLevel !== policies.minimumLevel}
          pending={section.pending('patients')}
          error={section.error('patients')}
          onSave={() => section.run({ section: 'patients', body: { minimumLevel } })}
        >
          <Radio.Group label={t('patients.level')} value={minimumLevel} onChange={(v) => setMinimumLevel(v as Policies['minimumLevel'])}>
            <Stack gap="xs" mt={6}>
              {a.minimumLevel.map((l) => (
                <Radio key={l} value={l} label={mark(t(`patients.value.${l}`), l === d.minimumLevel)} description={t(`patients.valueHelp.${l}`)} />
              ))}
            </Stack>
          </Radio.Group>
        </SectionCard>

        <SectionCard
          title={t('prices.title')}
          help={t('prices.help')}
          dirty={!same(prices, { defaultPrice: policies.defaultPrice, priceVisibility: policies.priceVisibility })}
          pending={section.pending('prices')}
          error={section.error('prices')}
          onSave={() => section.run({ section: 'prices', body: prices })}
        >
          <NumberInput
            label={t('prices.defaultPrice')}
            description={t('prices.defaultPriceHelp')}
            min={0}
            max={1000000}
            step={100}
            allowDecimal={false}
            allowNegative={false}
            suffix=" DA"
            dir="ltr"
            value={prices.defaultPrice ?? ''}
            onChange={(v) => setPrices({ ...prices, defaultPrice: v === '' || v === null ? null : Number(v) })}
          />
          <Radio.Group
            label={t('prices.visibility')}
            value={prices.priceVisibility}
            onChange={(v) => setPrices({ ...prices, priceVisibility: v as Policies['priceVisibility'] })}
          >
            <Group gap="lg" mt={6}>
              {a.priceVisibility.map((v) => (
                <Radio key={v} value={v} label={mark(t(`prices.value.${v}`), v === d.priceVisibility)} />
              ))}
            </Group>
          </Radio.Group>
        </SectionCard>

        <SectionCard
          title={t('exposure.title')}
          help={t('exposure.help')}
          dirty={exposure !== policies.profileExposure}
          pending={section.pending('exposure')}
          error={section.error('exposure')}
          onSave={() => section.run({ section: 'exposure', body: { profileExposure: exposure } })}
        >
          <Radio.Group label={t('exposure.label')} value={exposure} onChange={(v) => setExposure(v as Policies['profileExposure'])}>
            <Stack gap="xs" mt={6}>
              {a.profileExposure.map((x) => (
                <Radio key={x} value={x} label={mark(t(`exposure.value.${x}`), x === d.profileExposure)} description={t(`exposure.valueHelp.${x}`)} />
              ))}
            </Stack>
          </Radio.Group>
        </SectionCard>

        <SectionCard
          title={t('channels.title')}
          help={t('channels.help')}
          dirty={!same([...channels].sort(), [...policies.allowedChannels].sort())}
          pending={section.pending('channels')}
          error={section.error('channels')}
          onSave={() => section.run({ section: 'channels', body: { allowedChannels: channels } })}
        >
          <Stack gap="xs">
            {a.allowedChannels.map((c) => (
              <Checkbox
                key={c}
                label={mark(t(`channels.value.${c}`), d.allowedChannels.includes(c))}
                description={c === 'IN_APP' ? t('channels.inAppAlways') : c === 'SMS' ? t('channels.smsHelp') : undefined}
                // IN_APP is always on (NOT_ALLOWED otherwise).
                disabled={c === 'IN_APP'}
                checked={c === 'IN_APP' || channels.includes(c)}
                onChange={(e) => {
                  const on = e.currentTarget.checked;
                  setChannels((old) => {
                    const next = on ? [...new Set([...old, c])] : old.filter((x) => x !== c);
                    return next.includes('IN_APP') ? next : ['IN_APP', ...next];
                  });
                }}
              />
            ))}
          </Stack>
        </SectionCard>
      </SimpleGrid>
      {section.toast.node}
    </>
  );
}

/**
 * DOC-08: policies, /doctor/policies. Each card saves on its own; the booking mode switches at once (FL-22).
 * In the first pass the page reads the values only (FEATURES.policyEditing, FEATURES.bookingModeSwitch).
 */
export default function PoliciesPage() {
  const { t } = useTranslation('doctorPolicies');
  const q = usePolicies();
  return (
    <Container size="lg" py="lg" w="100%">
      <Stack gap="md">
        <div>
          <Title order={1} fz="h2">
            {t('title')}
          </Title>
          <Text c="dimmed">{t(FEATURES.policyEditing ? 'subtitle' : 'subtitleReadOnly')}</Text>
        </div>
        {!FEATURES.policyEditing && (
          <Alert color="blue" icon={<IconInfoCircle aria-hidden />}>
            {t('readOnly')}
          </Alert>
        )}
        {q.isLoading ? (
          <Stack gap="md" aria-busy="true" aria-label={t('loading')}>
            <Skeleton height={140} />
            <SimpleGrid cols={{ base: 1, md: 2 }} spacing="lg">
              <Skeleton height={220} />
              <Skeleton height={220} />
            </SimpleGrid>
          </Stack>
        ) : q.error || !q.data ? (
          <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />
        ) : (
          <>
            <BookingModeCard policies={q.data} />
            {/* Each card keeps its own edits; a saved card compares against the stored values again. */}
            <PolicyCards policies={q.data} />
            {FEATURES.policyEditing && (
              <Text size="xs" c="dimmed">
                {t('auditNote')}
              </Text>
            )}
          </>
        )}
      </Stack>
    </Container>
  );
}
