import { useMemo } from 'react';
import { Card, Container, Group, SegmentedControl, SimpleGrid, Skeleton, Stack, Table, Text, Title } from '@mantine/core';
import { IconAlertTriangle, IconFileCheck, IconStethoscope, IconUsers } from '@tabler/icons-react';
import { useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useAccountStats, useAppointmentStats, useDoctorStats, useNotificationStats, type AppointmentStats } from '../api/stats';
import { CounterTile } from '../components/CounterTile';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr } from '../../../shared/ui/Ltr';
import { addDaysLocal, formatDayShort, todayLocal } from '../../../shared/lib/format';
import type { components } from '../../../shared/api/schema';

type AppointmentStatus = components['schemas']['AppointmentStatus'];
/** The five v1 statuses, in the order of the table (FR-ADM-01). Stretch statuses join when the server sends them. */
const V1_STATUSES: AppointmentStatus[] = ['CONFIRMED', 'COMPLETED', 'NO_SHOW', 'CANCELLED_BY_PATIENT', 'CANCELLED_BY_DOCTOR'];
const RANGES = ['7', '30'] as const;
type Range = (typeof RANGES)[number];

function statusesOf(stats: AppointmentStats | undefined): AppointmentStatus[] {
  const seen = new Set<AppointmentStatus>(V1_STATUSES);
  for (const d of stats?.days ?? []) for (const c of d.counts) seen.add(c.status);
  return [...seen];
}

/** ADM-01's table: one row per day, one column per status, totals at the bottom (W-74). */
function AppointmentsTable({ stats }: { stats: AppointmentStats }) {
  const { t, i18n } = useTranslation('admin');
  const { t: tc } = useTranslation();
  const statuses = statusesOf(stats);
  const countOf = (day: AppointmentStats['days'][number], s: AppointmentStatus) => day.counts.find((c) => c.status === s)?.count ?? 0;
  const totals = statuses.map((s) => stats.days.reduce((n, d) => n + countOf(d, s), 0));
  // Newest day first: the admin reads today at the top.
  const days = [...stats.days].reverse();

  return (
    <Table.ScrollContainer minWidth={640}>
      <Table striped highlightOnHover withTableBorder>
        <Table.Thead>
          <Table.Tr>
            <Table.Th>{t('dashboard.day')}</Table.Th>
            {statuses.map((s) => (
              <Table.Th key={s} ta="end">
                {tc(`status.${s}`)}
              </Table.Th>
            ))}
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {days.map((d) => (
            <Table.Tr key={d.date}>
              <Table.Td>
                <Ltr>{formatDayShort(i18n.language, d.date)}</Ltr>
              </Table.Td>
              {statuses.map((s) => (
                <Table.Td key={s} ta="end">
                  <Ltr>{countOf(d, s)}</Ltr>
                </Table.Td>
              ))}
            </Table.Tr>
          ))}
        </Table.Tbody>
        <Table.Tfoot>
          <Table.Tr>
            <Table.Th>{t('dashboard.total')}</Table.Th>
            {totals.map((n, i) => (
              <Table.Th key={statuses[i]} ta="end">
                <Ltr>{n}</Ltr>
              </Table.Th>
            ))}
          </Table.Tr>
        </Table.Tfoot>
      </Table>
    </Table.ScrollContainer>
  );
}

/** ADM-01: dashboard, /admin. Counter tiles (CMP-A1) and the appointments per status per day. */
export default function DashboardPage() {
  const { t } = useTranslation('admin');
  const [sp, setSp] = useSearchParams();
  const range: Range = RANGES.includes(sp.get('days') as Range) ? (sp.get('days') as Range) : '7';
  const today = todayLocal();
  const from = useMemo(() => addDaysLocal(today, -(Number(range) - 1)), [today, range]);

  const accounts = useAccountStats();
  const doctors = useDoctorStats();
  const appointments = useAppointmentStats(from, today);
  const notifications = useNotificationStats(from, today);

  const row = (role: 'PATIENT' | 'DOCTOR' | 'ADMIN') => accounts.data?.byRole.find((r) => r.role === role);
  const patients = row('PATIENT');
  const doctorRow = row('DOCTOR');
  const admins = row('ADMIN');
  const failed = notifications.data ? notifications.data.failed.email + notifications.data.failed.sms : null;
  const tileError = accounts.error ?? doctors.error ?? notifications.error;

  return (
    <Container size="xl" py="lg" w="100%">
      <Stack gap="lg">
        <Group justify="space-between" align="flex-end" wrap="wrap" gap="sm">
          <div>
            <Title order={1} fz="h2">
              {t('dashboard.title')}
            </Title>
            <Text c="dimmed">{t('dashboard.subtitle')}</Text>
          </div>
          <SegmentedControl
            value={range}
            onChange={(v) => setSp(v === '7' ? {} : { days: v })}
            data={RANGES.map((r) => ({ value: r, label: t(`dashboard.range.${r}`) }))}
            aria-label={t('dashboard.rangeLabel')}
          />
        </Group>

        {tileError ? (
          <ErrorNotice
            error={tileError}
            onRetry={() => {
              void accounts.refetch();
              void doctors.refetch();
              void notifications.refetch();
            }}
          />
        ) : null}

        <SimpleGrid cols={{ base: 2, md: 3, lg: 5 }} spacing="md">
          <CounterTile
            label={t('dashboard.pending')}
            value={doctors.data?.pendingApplications ?? null}
            detail={t('dashboard.pendingDetail')}
            to="/admin/applications?status=submitted"
            attention
            icon={<IconFileCheck size={18} aria-hidden />}
          />
          <CounterTile
            label={t('dashboard.patients')}
            value={patients ? patients.active : null}
            detail={patients ? t('dashboard.suspendedCount', { count: patients.suspended }) : undefined}
            to="/admin/users?role=PATIENT"
            icon={<IconUsers size={18} aria-hidden />}
          />
          <CounterTile
            label={t('dashboard.doctorsListed')}
            value={doctors.data?.listed ?? null}
            detail={doctors.data ? t('dashboard.notListed', { count: doctors.data.notListed }) : undefined}
            to="/admin/users?role=DOCTOR"
            icon={<IconStethoscope size={18} aria-hidden />}
          />
          <CounterTile
            label={t('dashboard.doctorsByStatus')}
            value={doctorRow ? doctorRow.active + doctorRow.suspended + doctorRow.setupPending : null}
            detail={
              doctorRow
                ? t('dashboard.byStatus', { active: doctorRow.active, suspended: doctorRow.suspended, pending: doctorRow.setupPending })
                : undefined
            }
            to="/admin/users?role=DOCTOR&status=SUSPENDED"
          />
          <CounterTile
            label={t('dashboard.failed')}
            value={failed}
            detail={notifications.data ? t('dashboard.failedDetail', { email: notifications.data.failed.email, sms: notifications.data.failed.sms }) : undefined}
            attention
            icon={<IconAlertTriangle size={18} aria-hidden />}
          />
        </SimpleGrid>
        {admins && (
          <Text size="sm" c="dimmed">
            {t('dashboard.admins', { count: admins.active, pending: admins.setupPending })}
          </Text>
        )}

        <Card withBorder padding="lg">
          <Stack gap="sm">
            <Title order={2} fz="h4">
              {t('dashboard.appointments')}
            </Title>
            <Text size="sm" c="dimmed">
              {t('dashboard.appointmentsHelp')}
            </Text>
            {appointments.isLoading ? (
              <Skeleton height={260} />
            ) : appointments.error || !appointments.data ? (
              <ErrorNotice error={appointments.error} onRetry={() => void appointments.refetch()} />
            ) : (
              <AppointmentsTable stats={appointments.data} />
            )}
          </Stack>
        </Card>
      </Stack>
    </Container>
  );
}
