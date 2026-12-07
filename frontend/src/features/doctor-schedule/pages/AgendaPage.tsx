import { useMemo, useState } from 'react';
import {
  Alert,
  Anchor,
  Button,
  Card,
  Container,
  Drawer,
  Grid,
  Group,
  Paper,
  SegmentedControl,
  Skeleton,
  Stack,
  Switch,
  Text,
  Title,
  UnstyledButton,
} from '@mantine/core';
import { IconChevronLeft, IconChevronRight, IconInfoCircle, IconPlus } from '@tabler/icons-react';
import dayjs from 'dayjs';
import { Link, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useAgenda, type Agenda, type PracticeAppointment } from '../api/agenda';
import { AppointmentPanel } from '../components/AppointmentPanel';
import { DayDate, When } from '../components/When';
import { SetupChecklist } from '../components/SetupChecklist';
import { WeekTimeline, type TimelineBand, type TimelineBlock } from '../components/WeekTimeline';
import { dayOfWeekOf, hourRange, toMinutes, weekStartOf } from '../lib/week';
import { useSupportContact } from '../../search/api/reference';
import { ApiError } from '../../../shared/api/errors';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr, Name } from '../../../shared/ui/Ltr';
import { OfferingBadge } from '../../../shared/ui/OfferingBadge';
import { AttendanceChip, StatusBadge } from '../../../shared/ui/StatusBadge';
import { useSavedToast } from '../../../shared/ui/SavedToast';
import { formatTime, localDateOf, todayLocal, weekdayShort } from '../../../shared/lib/format';
import { useIsWide } from '../../../shared/lib/useIsWide';
import { FEATURES } from '../../../shared/lib/features';

type View = 'day' | 'week';
const isDate = (s: string | null): s is string => !!s && /^\d{4}-\d{2}-\d{2}$/.test(s) && dayjs(s).isValid();
const addDays = (d: string, n: number) => dayjs(d).add(n, 'day').format('YYYY-MM-DD');
const ddmm = (d: string) => dayjs(d).format('DD/MM');
const ddmmyyyy = (d: string) => dayjs(d).format('DD/MM/YYYY');
/** The appointment's local "HH:mm" for placing it in the grid. */
const hhmm = (instant: string) => formatTime(instant);

const isDayOff = (agenda: Agenda | undefined, date: string) => !!agenda?.daysOff.some((d) => d.from <= date && date <= d.to);

/** One appointment row: time, patient, type, origin mark, status badge and the attendance chip. */
function AppointmentRow({ a, onOpen, selected }: { a: PracticeAppointment; onOpen: () => void; selected: boolean }) {
  const { t } = useTranslation('doctorSchedule');
  return (
    <UnstyledButton onClick={onOpen} style={{ inlineSize: '100%', minHeight: 'var(--touch-target)' }} aria-current={selected || undefined}>
      <Paper withBorder p="sm" style={selected ? { borderColor: 'var(--mantine-primary-color-filled)', borderWidth: 2 } : undefined}>
        <Group justify="space-between" wrap="nowrap" align="flex-start">
          <Stack gap={2} style={{ minWidth: 0 }}>
            <Text size="sm" fw={600}>
              <Ltr>{`${formatTime(a.startAt)}–${formatTime(a.endAt)}`}</Ltr> · <Name>{a.patient.firstName}</Name> <Name>{a.patient.familyName}</Name>
            </Text>
            <Text size="xs" c="dimmed">
              {[a.consultationType?.name, t(`originShort.${a.patient.origin}`)].filter(Boolean).join(' · ')}
            </Text>
            {a.cancellation?.movedTo && (
              <Text size="xs" c="dimmed">
                {t('panel.movedTo')} <When start={a.cancellation.movedTo.startAt} />
              </Text>
            )}
          </Stack>
          <Stack gap={4} align="flex-end">
            <StatusBadge status={a.status} />
            {a.attendanceConfirmedAt && <AttendanceChip />}
          </Stack>
        </Group>
      </Paper>
    </UnstyledButton>
  );
}

/** DOC-02: agenda, /doctor/agenda?view=&date=. Day is the phone default, week the wide default (W-50). */
export default function AgendaPage() {
  const { t, i18n } = useTranslation('doctorSchedule');
  const wide = useIsWide();
  const [sp, setSp] = useSearchParams();
  const toast = useSavedToast();
  const support = useSupportContact();
  const [showCancelled, setShowCancelled] = useState(false);
  const [selectedId, setSelectedId] = useState<number | null>(null);

  const today = todayLocal();
  const view: View = sp.get('view') === 'day' || sp.get('view') === 'week' ? (sp.get('view') as View) : wide ? 'week' : 'day';
  const date = isDate(sp.get('date')) ? sp.get('date')! : today;
  const from = view === 'week' ? weekStartOf(date) : date;
  const to = view === 'week' ? addDays(from, 6) : date;
  const q = useAgenda(from, to, showCancelled);

  const go = (next: { view?: View; date?: string }) => {
    setSelectedId(null);
    setSp({ view: next.view ?? view, date: next.date ?? date });
  };
  const step = view === 'week' ? 7 : 1;

  const appointments = useMemo(
    () => [...(q.data?.appointments ?? [])].sort((x, y) => x.startAt.localeCompare(y.startAt)),
    [q.data],
  );
  const selected = appointments.find((a) => a.id === selectedId) ?? null;
  const dayLabel = (d: string) => `${weekdayShort(i18n.language, dayjs(d))} ${ddmmyyyy(d)}`;

  const suspended = q.error instanceof ApiError && q.error.code === 'ACCOUNT_SUSPENDED';
  if (suspended) {
    const email = support.data?.supportEmail ?? 'support@sehatii.dz';
    return (
      <Container size="sm" py="xl">
        <Alert color="red" title={t('suspended.title')} role="alert">
          {t('suspended.body')}{' '}
          <Anchor href={`mailto:${email}`}>
            <Ltr>{email}</Ltr>
          </Anchor>
        </Alert>
      </Container>
    );
  }

  const dateBar = (
    <Group justify="space-between" wrap="wrap" gap="sm">
      <Group gap="xs" wrap="nowrap">
        <Button variant="default" onClick={() => go({ date: addDays(date, -step) })} aria-label={t('bar.previous')} style={{ minWidth: 'var(--touch-target)', minHeight: 'var(--touch-target)' }} px="xs">
          <DirIcon>
            <IconChevronLeft size={18} aria-hidden />
          </DirIcon>
        </Button>
        <Text fw={600} aria-live="polite">
          {view === 'week' ? <Ltr>{`${ddmm(from)} – ${ddmmyyyy(to)}`}</Ltr> : <DayDate date={date} />}
        </Text>
        <Button variant="default" onClick={() => go({ date: addDays(date, step) })} aria-label={t('bar.next')} style={{ minWidth: 'var(--touch-target)', minHeight: 'var(--touch-target)' }} px="xs">
          <DirIcon>
            <IconChevronRight size={18} aria-hidden />
          </DirIcon>
        </Button>
        <Button variant="subtle" onClick={() => go({ date: today })} style={{ minHeight: 'var(--touch-target)' }}>
          {t('bar.today')}
        </Button>
      </Group>
      <Group gap="md" wrap="wrap">
        <SegmentedControl
          value={view}
          onChange={(v) => go({ view: v as View })}
          data={[
            { value: 'day', label: t('bar.day') },
            { value: 'week', label: t('bar.week') },
          ]}
          aria-label={t('bar.viewLabel')}
        />
        <Switch label={t('bar.showCancelled')} checked={showCancelled} onChange={(e) => setShowCancelled(e.currentTarget.checked)} />
      </Group>
    </Group>
  );

  const loading = (
    <Stack gap="sm" aria-busy="true" aria-label={t('loading')}>
      {[0, 1, 2].map((i) => (
        <Skeleton key={i} height={64} radius="md" />
      ))}
    </Stack>
  );

  // ---- Day view (phone default; also wide) ----
  const dayView = (d: string) => {
    const agenda = q.data;
    const wins = (agenda?.windows ?? []).filter((w) => w.date === d).sort((a, b) => toMinutes(a.startTime) - toMinutes(b.startTime));
    const ofDay = appointments.filter((a) => localDateOf(a.startAt) === d);
    const inWindow = (a: PracticeAppointment, w: (typeof wins)[number]) =>
      a.offering.id === w.offeringId && toMinutes(hhmm(a.startAt)) >= toMinutes(w.startTime) && toMinutes(hhmm(a.startAt)) < toMinutes(w.endTime);
    const outside = ofDay.filter((a) => !wins.some((w) => inWindow(a, w)));
    const off = isDayOff(agenda, d);

    return (
      <Stack gap="sm">
        {off && (
          <Alert color="gray" icon={<IconInfoCircle aria-hidden />}>
            {t('dayOffBanner', { day: dayLabel(d) })}{' '}
            <Anchor component={Link} to="/doctor/schedule">
              {t('editInSchedule')}
            </Anchor>
          </Alert>
        )}
        {wins.map((w) => {
          const list = ofDay.filter((a) => inWindow(a, w));
          return (
            <Card key={`${w.id}-${w.date}`} withBorder padding="sm">
              <Stack gap="xs">
                <Group gap="xs">
                  <OfferingBadge type={w.offeringType} />
                  <Text size="sm" fw={500}>
                    <Ltr>{`${w.startTime} – ${w.endTime}`}</Ltr>
                  </Text>
                </Group>
                {list.length === 0 ? (
                  <Text size="sm" c="dimmed">
                    {t('windowFree')}
                  </Text>
                ) : (
                  list.map((a) => <AppointmentRow key={a.id} a={a} selected={a.id === selectedId} onOpen={() => setSelectedId(a.id)} />)
                )}
              </Stack>
            </Card>
          );
        })}
        {outside.length > 0 && (
          <Card withBorder padding="sm">
            <Stack gap="xs">
              <Text size="sm" fw={500}>
                {t('outsideWindows')}
              </Text>
              {outside.map((a) => (
                <AppointmentRow key={a.id} a={a} selected={a.id === selectedId} onOpen={() => setSelectedId(a.id)} />
              ))}
            </Stack>
          </Card>
        )}
        {wins.length === 0 && ofDay.length === 0 && !off && (
          <Card withBorder padding="lg">
            <Stack gap="xs" align="flex-start">
              <Text fw={600}>{t('emptyDay')}</Text>
              <Text size="sm" c="dimmed">
                {t('noWindowFor', { day: t(`day.${dayOfWeekOf(d)}`) })}
              </Text>
              <Button component={Link} to="/doctor/schedule" variant="light" style={{ minHeight: 'var(--touch-target)' }}>
                {t('openSchedule')}
              </Button>
            </Stack>
          </Card>
        )}
      </Stack>
    );
  };

  // ---- Phone week: a list of seven days with counts ----
  const phoneWeek = () => (
    <Stack gap="xs">
      {Array.from({ length: 7 }, (_, i) => addDays(from, i)).map((d) => {
        const count = appointments.filter((a) => localDateOf(a.startAt) === d && !a.status.startsWith('CANCELLED')).length;
        const wins = (q.data?.windows ?? []).filter((w) => w.date === d);
        const off = isDayOff(q.data, d);
        return (
          <UnstyledButton key={d} onClick={() => go({ view: 'day', date: d })} style={{ minHeight: 'var(--touch-target)' }}>
            <Paper withBorder p="sm" style={off ? { backgroundImage: 'repeating-linear-gradient(135deg, var(--mantine-color-gray-2) 0 1px, transparent 1px 8px)' } : undefined}>
              <Group justify="space-between" wrap="nowrap">
                <Stack gap={2}>
                  <Text fw={600}>
                    <DayDate date={d} withYear={false} />
                  </Text>
                  <Text size="xs" c="dimmed">
                    {off
                      ? t('dayOff')
                      : wins.length === 0
                        ? t('noWindow')
                        : wins.map((w) => `${t(`offeringShort.${w.offeringType}`)} ${w.startTime.slice(0, 2)}–${w.endTime.slice(0, 2)}`).join(' · ')}
                  </Text>
                </Stack>
                {!off && <Text size="sm">{t('appointments', { count })}</Text>}
              </Group>
            </Paper>
          </UnstyledButton>
        );
      })}
    </Stack>
  );

  // ---- Wide week: CMP-D1 in agenda mode ----
  const wideWeek = () => {
    const days = Array.from({ length: 7 }, (_, i) => addDays(from, i));
    const wins = q.data?.windows ?? [];
    const bands: TimelineBand[] = wins.map((w) => ({
      key: `${w.id}-${w.date}`,
      day: days.indexOf(w.date),
      startTime: w.startTime,
      endTime: w.endTime,
      type: w.offeringType,
      state: 'edit',
      label: t(`offeringShort.${w.offeringType}`),
    }));
    const blocks: TimelineBlock[] = appointments
      .filter((a) => days.includes(localDateOf(a.startAt)))
      .map((a) => ({
        key: a.id,
        day: days.indexOf(localDateOf(a.startAt)),
        startTime: hhmm(a.startAt),
        endTime: localDateOf(a.endAt) === localDateOf(a.startAt) ? hhmm(a.endAt) : '23:55',
        label: `${a.patient.firstName} ${a.patient.familyName.charAt(0)}.`,
        cancelled: a.status.startsWith('CANCELLED'),
        selected: a.id === selectedId,
        onClick: () => setSelectedId(a.id),
      }));
    const range = hourRange([...wins, ...blocks.map((b) => ({ startTime: b.startTime, endTime: b.endTime }))], false);
    return (
      <WeekTimeline
        ariaLabel={t('weekLabel')}
        days={days.map((d) => ({ key: d, label: <DayDate date={d} withYear={false} />, dayOff: isDayOff(q.data, d) }))}
        range={range}
        bands={bands}
        blocks={blocks}
      />
    );
  };

  const content = q.isLoading ? (
    loading
  ) : q.error ? (
    <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />
  ) : view === 'day' ? (
    dayView(date)
  ) : wide ? (
    wideWeek()
  ) : (
    phoneWeek()
  );

  const panel = selected ? (
    <AppointmentPanel
      key={`${selected.id}-${selected.status}`}
      appointment={selected}
      onChanged={(message) => {
        toast.show(message);
      }}
    />
  ) : null;

  return (
    <Container size="xl" py="lg">
      <Stack gap="md">
        <Group justify="space-between" align="center" wrap="wrap" gap="sm">
          <Title order={1} fz="h2">
            {t('title')}
          </Title>
          {/* DOC-03: a phone or walk-in appointment. */}
          {FEATURES.manualAppointments && (
            <Button component={Link} to="/doctor/appointments/new" leftSection={<IconPlus size={16} aria-hidden />} style={{ minHeight: 'var(--touch-target)' }}>
              {t('add.open')}
            </Button>
          )}
        </Group>
        <SetupChecklist />
        {dateBar}
        {wide ? (
          <Grid gap="lg">
            <Grid.Col span={selected ? 8 : 12}>{content}</Grid.Col>
            {selected && (
              <Grid.Col span={4}>
                <Card withBorder padding="md" style={{ position: 'sticky', insetBlockStart: 'calc(var(--mantine-spacing-xl) * 3)' }}>
                  <Stack gap="xs">
                    <Group justify="flex-end">
                      <Button variant="subtle" size="xs" onClick={() => setSelectedId(null)}>
                        {t('panel.close')}
                      </Button>
                    </Group>
                    {panel}
                  </Stack>
                </Card>
              </Grid.Col>
            )}
          </Grid>
        ) : (
          content
        )}
      </Stack>
      {!wide && (
        <Drawer opened={!!selected} onClose={() => setSelectedId(null)} position="bottom" size="auto" title={t('panel.title')}>
          {panel}
        </Drawer>
      )}
      {toast.node}
    </Container>
  );
}
