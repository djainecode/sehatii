import { Anchor, Button, Container, Group, Stack, Text, Title } from '@mantine/core';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useMyAppointments, type AppointmentListItem } from '../api/appointments';
import { PaginatedList } from '../../../shared/ui/PaginatedList';
import { AttendanceChip, StatusBadge } from '../../../shared/ui/StatusBadge';
import { EmptyState } from '../../../shared/ui/EmptyState';
import { Ltr, Name } from '../../../shared/ui/Ltr';
import { formatDate, formatTime } from '../../../shared/lib/format';
import { locationLineText } from '../../../shared/ui/DoctorCard';
import { PAGE_SIZE } from '../../../shared/lib/config';

/** PAT-02: my upcoming appointments. The server applies the rule (FR-CAN-07); the page only lists. */
export default function MyAppointmentsPage() {
  const { t } = useTranslation('appointments');
  const navigate = useNavigate();
  const [sp, setSp] = useSearchParams();
  const raw = Number(sp.get('page'));
  const page = Number.isInteger(raw) && raw >= 1 ? raw : 1; // out-of-range values fall back to page 1
  const q = useMyAppointments(page, PAGE_SIZE);

  const place = (a: AppointmentListItem) => `${t(`offeringType.${a.offering.type}`, { ns: 'common' })} · ${locationLineText(t as never, a.offering.locationLine)}`.replace(/ · $/, '');
  const doctor = (a: AppointmentListItem) => (
    <>
      <Name>{a.doctor.firstName}</Name> <Name>{a.doctor.familyName}</Name>
    </>
  );
  const when = (a: AppointmentListItem) => (
    <>
      <Ltr>{formatDate(a.startAt)}</Ltr> · <Ltr>{formatTime(a.startAt)}</Ltr>
    </>
  );
  const badges = (a: AppointmentListItem) => (
    <Group gap="xs">
      <StatusBadge status={a.status} />
      {a.attendanceConfirmedAt && <AttendanceChip />}
    </Group>
  );

  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        <Title order={1} fz="h2">
          {t('list.title')}
        </Title>
        <PaginatedList<AppointmentListItem>
          items={q.data?.items}
          page={page}
          totalPages={q.data?.totalPages ?? 0}
          totalItems={q.data?.totalItems ?? 0}
          isLoading={q.isLoading}
          error={q.error}
          onRetry={() => void q.refetch()}
          onPage={(p) => setSp(p > 1 ? { page: String(p) } : {})}
          getKey={(a) => a.id}
          rowHref={(a) => `/appointments/${a.id}`}
          onOpen={(a) => navigate(`/appointments/${a.id}`)}
          renderCard={(a) => (
            <Group justify="space-between" align="flex-start" wrap="nowrap">
              <Stack gap={2}>
                <Text fw={600}>{doctor(a)}</Text>
                <Text size="sm" c="dimmed">
                  {place(a)}
                </Text>
                <Text size="sm">{when(a)}</Text>
              </Stack>
              <Stack gap={4} align="flex-end">
                {badges(a)}
              </Stack>
            </Group>
          )}
          columns={[
            { header: t('list.doctor'), render: (a) => <Text fw={600}>{doctor(a)}</Text> },
            { header: t('list.place'), render: place },
            { header: t('list.when'), render: when },
            { header: t('list.status'), render: badges },
          ]}
          empty={
            <EmptyState
              title={t('list.emptyTitle')}
              body={t('list.emptyBody')}
              action={
                <Button component={Link} to="/">
                  {t('list.findDoctor')}
                </Button>
              }
            />
          }
          footer={
            __USE_MOCK__ ? undefined : (
              <Text size="sm" c="dimmed">
                {t('list.hint')}
              </Text>
            )
          }
        />
        <Anchor component={Link} to="/" size="sm">
          {t('list.findDoctor')}
        </Anchor>
      </Stack>
    </Container>
  );
}
