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
  Skeleton,
  Stack,
  Switch,
  Tabs,
  Text,
  Title,
  UnstyledButton,
} from '@mantine/core';
import { IconChevronRight, IconInfoCircle, IconLock, IconPlus } from '@tabler/icons-react';
import { Link, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useOfferings, type Offering } from '../../doctor-profile/api/offerings';
import { useWindows, type Window } from '../api/schedule';
import { WeekTimeline, type TimelineBand } from '../components/WeekTimeline';
import { WindowEditor, type EditorTarget } from '../components/WindowEditor';
import { DaysOffPanel } from '../components/DaysOffPanel';
import { WEEK, hourRange, slotsOf, toHHMM, toMinutes, type DayOfWeek } from '../lib/week';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { OfferingBadge } from '../../../shared/ui/OfferingBadge';
import { Ltr } from '../../../shared/ui/Ltr';
import { useSavedToast } from '../../../shared/ui/SavedToast';
import { useIsWide } from '../../../shared/lib/useIsWide';

const IN_PERSON = ['CABINET', 'CLINIC'];
/** On an empty schedule Saturday to Thursday are ticked and Friday is not (W-45). */
const NEW_SCHEDULE_DAYS: DayOfWeek[] = ['SATURDAY', 'SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY'];

/** Phone: the windows of one day, own and claimed, with the free time between them. */
function DayList({
  day,
  windows,
  offering,
  offerings,
  onOpen,
  onShowOffering,
}: {
  day: DayOfWeek;
  windows: Window[];
  offering: Offering;
  offerings: Offering[];
  onOpen: (w: Window) => void;
  onShowOffering: (id: number) => void;
}) {
  const { t } = useTranslation('doctorSchedule');
  const { t: tu } = useTranslation('practiceUi');
  const ofDay = windows.filter((w) => w.dayOfWeek === day).sort((a, b) => toMinutes(a.startTime) - toMinutes(b.startTime));
  const typeOf = (id: number) => offerings.find((o) => o.id === id)?.type;

  return (
    <Stack gap="xs">
      {ofDay.length === 0 && (
        <Text size="sm" c="dimmed">
          {t('builder.noWindowThatDay')}
        </Text>
      )}
      {ofDay.map((w, i) => {
        const prev = ofDay[i - 1];
        const gap = prev && toMinutes(w.startTime) > toMinutes(prev.endTime);
        const own = w.offeringId === offering.id;
        const slots = slotsOf(w.startTime, w.endTime, offering.slotLength.effective);
        const type = typeOf(w.offeringId);
        return (
          <Stack key={w.id} gap="xs">
            {gap && (
              <Text size="xs" c="dimmed" ta="center">
                {t('builder.freeTime')} <Ltr>{`${prev.endTime} – ${w.startTime}`}</Ltr>
              </Text>
            )}
            {own ? (
              <UnstyledButton onClick={() => onOpen(w)} style={{ minHeight: 'var(--touch-target)' }}>
                <Paper withBorder p="sm">
                  <Group justify="space-between" wrap="nowrap">
                    <div>
                      <Text fw={600}>
                        <Ltr>{`${w.startTime} – ${w.endTime}`}</Ltr>
                      </Text>
                      <Text size="sm" c="dimmed">
                        {t('builder.slotsLine', { count: slots.count, slot: offering.slotLength.effective })}
                      </Text>
                    </div>
                    {w.futureBookingCount > 0 && (
                      <Group gap={4} wrap="nowrap">
                        <IconLock size={16} aria-hidden />
                        <Text size="sm">{t('builder.booked', { count: w.futureBookingCount })}</Text>
                      </Group>
                    )}
                  </Group>
                </Paper>
              </UnstyledButton>
            ) : (
              <Paper withBorder p="sm" style={{ borderStyle: 'dashed', opacity: 0.75 }}>
                <Group justify="space-between" wrap="wrap" gap="xs">
                  <Group gap="xs">
                    <Text size="sm">
                      <Ltr>{`${w.startTime} – ${w.endTime}`}</Ltr>
                    </Text>
                    {type && <OfferingBadge type={type} state="off" />}
                  </Group>
                  <Anchor component="button" type="button" size="sm" onClick={() => onShowOffering(w.offeringId)}>
                    {t('builder.claimedBy', { offering: type ? tu(`offering.${type}`) : '' })}{' '}
                    <DirIcon>
                      <IconChevronRight size={14} aria-hidden />
                    </DirIcon>
                  </Anchor>
                </Group>
              </Paper>
            )}
          </Stack>
        );
      })}
    </Stack>
  );
}

/** DOC-04: schedule builder, /doctor/schedule?offering=. One offering is edited at a time (W-44). */
export default function ScheduleBuilderPage() {
  const { t } = useTranslation('doctorSchedule');
  const { t: tu } = useTranslation('practiceUi');
  const wide = useIsWide();
  const [sp, setSp] = useSearchParams();
  const offerings = useOfferings();
  const windows = useWindows();
  const toast = useSavedToast();
  const [tab, setTab] = useState<string>('windows');
  const [day, setDay] = useState<DayOfWeek>('SATURDAY');
  const [target, setTarget] = useState<EditorTarget | null>(null);
  const [fullDay, setFullDay] = useState(false);

  const list = useMemo(() => offerings.data?.items ?? [], [offerings.data]);
  const all = useMemo(() => windows.data?.items ?? [], [windows.data]);
  const requested = Number(sp.get('offering'));
  const offering = list.find((o) => o.id === requested) ?? list.find((o) => o.active) ?? list[0];
  const phoneOnly = offerings.data?.bookingMode === 'PHONE_ONLY';
  const own = useMemo(() => all.filter((w) => w.offeringId === offering?.id), [all, offering?.id]);

  const selectOffering = (id: number) => {
    setTarget(null);
    setSp({ offering: String(id) });
  };
  const done = (message: string) => {
    setTarget(null);
    toast.show(message);
  };
  const openAdd = (days: DayOfWeek[], startTime?: string, endTime?: string) => setTarget({ mode: 'add', days, startTime, endTime });

  const header = (
    <div>
      <Title order={1} fz="h2">
        {t('builder.title')}
      </Title>
      <Text c="dimmed">{t('builder.subtitle')}</Text>
    </div>
  );

  if (offerings.isLoading || windows.isLoading) {
    return (
      <Container size="xl" py="lg">
        <Stack gap="md" aria-busy="true" aria-label={t('loading')}>
          {header}
          <Skeleton height={40} />
          <Skeleton height={wide ? 480 : 240} />
        </Stack>
      </Container>
    );
  }
  if (offerings.error || windows.error) {
    return (
      <Container size="xl" py="lg">
        <Stack gap="md">
          {header}
          <ErrorNotice
            error={offerings.error ?? windows.error}
            onRetry={() => {
              void offerings.refetch();
              void windows.refetch();
            }}
          />
        </Stack>
      </Container>
    );
  }

  // No offering yet: point to DOC-05 (DOC-04 H, state 1).
  if (!offering) {
    return (
      <Container size="xl" py="lg">
        <Stack gap="md">
          {header}
          <Card withBorder padding="lg">
            <Stack gap="sm">
              <Title order={2} fz="h4">
                {t('builder.noOfferingTitle')}
              </Title>
              <Text>{t('builder.noOfferingBody')}</Text>
              <Button component={Link} to="/doctor/offerings" style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}>
                {t('builder.addOffering')}
              </Button>
            </Stack>
          </Card>
          <Card withBorder padding="lg">
            <DaysOffPanel onSaved={toast.show} />
          </Card>
        </Stack>
        {toast.node}
      </Container>
    );
  }

  const readOnly = !offering.active;
  const offeringTabs = (
    <Tabs value={String(offering.id)} onChange={(v) => v && selectOffering(Number(v))}>
      <Tabs.List>
        {list.map((o) => (
          <Tabs.Tab key={o.id} value={String(o.id)} style={{ minHeight: 'var(--touch-target)' }}>
            <OfferingBadge type={o.type} state={o.active ? 'active' : 'off'} selected={o.id === offering.id} />
          </Tabs.Tab>
        ))}
      </Tabs.List>
    </Tabs>
  );

  const banners = (
    <>
      {readOnly && (
        <Alert color="gray" role="status">
          {t('builder.inactive')}{' '}
          <Anchor component={Link} to="/doctor/offerings">
            {t('builder.reactivateInOfferings')}
          </Anchor>
        </Alert>
      )}
      {phoneOnly && IN_PERSON.includes(offering.type) && (
        <Alert color="blue" icon={<IconInfoCircle aria-hidden />}>
          {t('builder.phoneOnly')}
        </Alert>
      )}
      {!readOnly && own.length === 0 && (
        <Card withBorder padding="md">
          <Stack gap="xs">
            <Text fw={600}>{t('builder.noWindowTitle')}</Text>
            <Text size="sm">{t('builder.noWindowBody')}</Text>
            <Button leftSection={<IconPlus size={16} aria-hidden />} onClick={() => openAdd(NEW_SCHEDULE_DAYS)} style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}>
              {t('builder.addFirst')}
            </Button>
          </Stack>
        </Card>
      )}
    </>
  );

  const editor = target && !readOnly && (
    <WindowEditor
      key={target.mode === 'edit' ? `e${target.window.id}-${target.window.version}` : `a${target.days.join()}${target.startTime ?? ''}`}
      target={target}
      offering={offering}
      offerings={list}
      onDone={done}
      onClose={() => setTarget(null)}
      onShowOffering={selectOffering}
    />
  );

  // ---- Wide: the week grid (CMP-D1) and a side panel ----
  if (wide) {
    const range = hourRange(all, fullDay);
    const typeOf = (id: number) => list.find((o) => o.id === id)?.type ?? 'CABINET';
    const bands: TimelineBand[] = all.map((w) => {
      const mine = w.offeringId === offering.id;
      const selected = target?.mode === 'edit' && target.window.id === w.id;
      return {
        key: w.id,
        day: WEEK.indexOf(w.dayOfWeek),
        startTime: w.startTime,
        endTime: w.endTime,
        type: typeOf(w.offeringId),
        state: !mine || readOnly ? 'other' : selected ? 'selected' : w.futureBookingCount > 0 ? 'locked' : 'edit',
        bookedCount: w.futureBookingCount,
        label: tu(`offering.${typeOf(w.offeringId)}`),
        onClick: mine ? (readOnly ? undefined : () => setTarget({ mode: 'edit', window: w })) : () => selectOffering(w.offeringId),
      };
    });
    return (
      <Container size="xl" py="lg">
        <Stack gap="md">
          <Group justify="space-between" align="flex-end">
            {header}
            <Switch label={t('builder.fullDay')} checked={fullDay} onChange={(e) => setFullDay(e.currentTarget.checked)} />
          </Group>
          {offeringTabs}
          <Text size="xs" c="dimmed">
            {t('builder.legend')}
          </Text>
          {banners}
          <Grid gap="lg">
            <Grid.Col span={8}>
              <WeekTimeline
                ariaLabel={t('builder.gridLabel')}
                days={WEEK.map((d) => ({ key: d, label: t(`dayShort.${d}`) }))}
                range={range}
                bands={bands}
                onEmptyArea={
                  readOnly
                    ? undefined
                    : (dayIndex, minutes) => openAdd([WEEK[dayIndex]], toHHMM(minutes), toHHMM(Math.min(minutes + 120, 24 * 60 - 5)))
                }
              />
            </Grid.Col>
            <Grid.Col span={4}>
              <Stack gap="md">
                <Card withBorder padding="md">
                  {editor || (
                    <Stack gap="xs">
                      <Text size="sm" c="dimmed">
                        {readOnly ? t('builder.inactive') : t('builder.panelHint')}
                      </Text>
                      {!readOnly && (
                        <Button variant="light" leftSection={<IconPlus size={16} aria-hidden />} onClick={() => openAdd(own.length ? ['SATURDAY'] : NEW_SCHEDULE_DAYS)} style={{ minHeight: 'var(--touch-target)' }}>
                          {t('builder.addWindow')}
                        </Button>
                      )}
                    </Stack>
                  )}
                </Card>
                <Card withBorder padding="md">
                  <Stack gap="xs">
                    <Title order={2} fz="h4">
                      {t('daysOff.title')}
                    </Title>
                    <DaysOffPanel onSaved={toast.show} />
                  </Stack>
                </Card>
              </Stack>
            </Grid.Col>
          </Grid>
        </Stack>
        {toast.node}
      </Container>
    );
  }

  // ---- Phone: tabs, a day strip and the day's list; the editor is a bottom sheet ----
  return (
    <Container size="xl" py="lg">
      <Stack gap="md">
        {header}
        <Tabs value={tab} onChange={(v) => setTab(v ?? 'windows')}>
          <Tabs.List grow>
            <Tabs.Tab value="windows" style={{ minHeight: 'var(--touch-target)' }}>
              {t('builder.weekly')}
            </Tabs.Tab>
            <Tabs.Tab value="daysOff" style={{ minHeight: 'var(--touch-target)' }}>
              {t('daysOff.title')}
            </Tabs.Tab>
          </Tabs.List>
          <Tabs.Panel value="windows" pt="md">
            <Stack gap="md">
              {offeringTabs}
              {banners}
              {/* Day chips wrap on a phone (correction CN-5); day names only, windows have no date. */}
              <Group gap="xs" role="tablist" aria-label={t('builder.days')}>
                {WEEK.map((d) => {
                  const count = own.filter((w) => w.dayOfWeek === d).length;
                  const active = d === day;
                  return (
                    <Button
                      key={d}
                      role="tab"
                      aria-selected={active}
                      variant={active ? 'filled' : 'default'}
                      onClick={() => setDay(d)}
                      style={{ minHeight: 'var(--touch-target)', minWidth: 'var(--touch-target)' }}
                      px="xs"
                    >
                      {t(`dayShort.${d}`)} <Ltr>{count ? ` ${count}` : ' –'}</Ltr>
                    </Button>
                  );
                })}
              </Group>
              <Text fw={600}>
                {t(`day.${day}`)} · {t('builder.summary', { count: own.filter((w) => w.dayOfWeek === day).length })}
              </Text>
              <DayList
                day={day}
                windows={all}
                offering={offering}
                offerings={list}
                onOpen={(w) => !readOnly && setTarget({ mode: 'edit', window: w })}
                onShowOffering={selectOffering}
              />
              {!readOnly && (
                <Button variant="light" leftSection={<IconPlus size={16} aria-hidden />} onClick={() => openAdd(own.length ? [day] : NEW_SCHEDULE_DAYS)} style={{ minHeight: 'var(--touch-target)' }}>
                  {t('builder.addOnDay', { day: t(`day.${day}`) })}
                </Button>
              )}
            </Stack>
          </Tabs.Panel>
          <Tabs.Panel value="daysOff" pt="md">
            <DaysOffPanel onSaved={toast.show} />
          </Tabs.Panel>
        </Tabs>
      </Stack>
      <Drawer opened={!!editor} onClose={() => setTarget(null)} position="bottom" size="auto" title={t('builder.title')}>
        {editor}
      </Drawer>
      {toast.node}
    </Container>
  );
}
