import { Anchor, Container, Skeleton, Stack, Title } from '@mantine/core';
import { IconArrowLeft } from '@tabler/icons-react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useAppointment } from '../api/appointments';
import { AppointmentDetail } from '../components/AppointmentDetail';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { NotFoundPage } from '../../../shared/ui/SystemPages';
import { ApiError } from '../../../shared/api/errors';

/** PAT-03: appointment detail. Another patient's appointment is a 404, never a 403. After a cancel the page stays here (W-15). */
export default function AppointmentPage() {
  const { t } = useTranslation('appointments');
  const { id } = useParams();
  const location = useLocation();
  const n = Number(id);
  const q = useAppointment('patient', Number.isFinite(n) ? n : undefined);
  const openCancel = (location.state as { openCancel?: boolean } | null)?.openCancel;

  if (!Number.isFinite(n) || (q.error instanceof ApiError && q.error.status === 404)) return <NotFoundPage />;

  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        <Anchor component={Link} to="/appointments" style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}>
          <DirIcon>
            <IconArrowLeft size={16} aria-hidden />
          </DirIcon>{' '}
          {t('detail.back')}
        </Anchor>
        <Title order={1} fz="h2">
          {t('detail.title')}
        </Title>
        {q.isLoading ? (
          <Skeleton height={260} aria-busy="true" />
        ) : q.isError ? (
          <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />
        ) : (
          q.data && (
            <AppointmentDetail
              kind="patient"
              appointment={q.data}
              refetch={() => void q.refetch()}
              rescheduleTo={`/appointments/${n}/reschedule`}
              appointmentPath={(i) => `/appointments/${i}`}
              openCancelOnMount={openCancel}
            />
          )
        )}
      </Stack>
    </Container>
  );
}
