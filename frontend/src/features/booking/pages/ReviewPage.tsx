import { useState } from 'react';
import { Alert, Button, Card, Container, Grid, Group, Skeleton, Stack, Text, Textarea, Title } from '@mantine/core';
import { Link, Navigate, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { usePublicDoctor } from '../api/doctor';
import { useBookAsPatient, useMyProfile } from '../api/booking';
import { choiceSearch, readChoice, summaryFromDoctor } from '../lib/summary';
import { AppointmentSummary } from '../../appointments/components/AppointmentSummary';
import { PolicyText } from '../../appointments/components/PolicyText';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr, Name } from '../../../shared/ui/Ltr';
import { NotFoundPage, ForbiddenPage } from '../../../shared/ui/SystemPages';
import { ApiError } from '../../../shared/api/errors';
import { useIdempotencyKey } from '../../../shared/lib/idempotency';
import { useIsWide } from '../../../shared/lib/useIsWide';
import { formatDate, formatTime } from '../../../shared/lib/format';
import { useSession } from '../../../app/session';
import classes from './ReviewPage.module.css';

const BACK = ['SLOT_TAKEN', 'SLOT_NOT_AVAILABLE', 'LEAD_TIME_NOT_MET'];

/** PAT-01: booking review for a logged-in patient. Nothing is editable but the visit address. */
export default function ReviewPage() {
  const { t } = useTranslation('booking');
  const navigate = useNavigate();
  const location = useLocation();
  const [sp] = useSearchParams();
  const wide = useIsWide();
  const { account, loading } = useSession();
  const slug = sp.get('doctor') ?? '';
  const choice = readChoice(sp);
  const doctor = usePublicDoctor(slug);
  const profile = useMyProfile(account?.role === 'PATIENT');
  const book = useBookAsPatient(slug);
  const key = useIdempotencyKey();
  const [address, setAddress] = useState('');
  const [addressError, setAddressError] = useState<string | null>(null);

  if (loading) return <Container size="sm" py="xl"><Skeleton height={200} /></Container>;
  if (!account) return <Navigate to={`/login?returnTo=${encodeURIComponent(location.pathname + location.search)}`} replace />;
  if (account.role !== 'PATIENT') return <ForbiddenPage />;
  if (!slug || choice.offeringId == null || !choice.start) return <Navigate to={slug ? `/doctors/${slug}` : '/'} replace />;
  if (doctor.isError) return doctor.error instanceof ApiError && doctor.error.status === 404 ? <NotFoundPage /> : <Container size="sm" py="xl"><ErrorNotice error={doctor.error} onRetry={() => void doctor.refetch()} /></Container>;
  const d = doctor.data;
  const offering = d?.offerings.find((o) => o.id === choice.offeringId);
  if (d && !offering) return <Navigate to={`/doctors/${slug}`} replace />;

  const isHome = offering?.type === 'HOME';
  const doctorPage = `/doctors/${slug}`;
  const changeTime = { pathname: doctorPage, search: choiceSearch(choice) };
  const notBookable = book.error instanceof ApiError && book.error.code === 'DOCTOR_NOT_BOOKABLE';

  const confirm = () => {
    if (isHome) {
      const v = address.trim();
      if (!v) return setAddressError(t('form.addressRequired'));
      if (v.length > 200) return setAddressError(t('common:fieldErrors.TOO_LONG'));
    }
    setAddressError(null);
    book.mutate(
      { offeringId: offering!.id, consultationTypeId: choice.typeId, startAt: choice.start!, patientAddress: isHome ? address.trim() : null, idempotencyKey: key.get() },
      {
        onSuccess: (res) => navigate(`/booking/confirmed/${res.appointment.id}`, { state: { booking: res }, replace: true }),
        onError: (e) => {
          const code = e instanceof ApiError ? e.code : undefined;
          if (code && BACK) if (BACK.includes(code)) navigate({ pathname: doctorPage, search: choiceSearch({ ...choice, start: null }) }, { state: { code } });
        },
      },
    );
  };

  const summary = d && offering ? summaryFromDoctor(d, offering.id, choice.typeId, choice.start, isHome ? address : null) : null;
  const ready = !!d && !!summary && !!profile.data;

  const confirmButton = (
    <Button size="md" fullWidth={!wide} loading={book.isPending} disabled={!ready || book.isPending || notBookable} onClick={confirm} style={{ minHeight: 'var(--touch-target)' }}>
      {t('review.confirm')}
    </Button>
  );

  const retriable = book.error && !(book.error instanceof ApiError && (BACK.includes(book.error.code ?? '') || notBookable));

  return (
    <Container size="lg" py="xl" className={wide ? undefined : classes.withBar}>
      <Stack gap="lg">
        <Title order={1} fz="h2">
          {t('review.title')}
        </Title>

        {notBookable && (
          <Alert color="red" title={t('common:errors.DOCTOR_NOT_BOOKABLE')} role="alert">
            <Group gap="sm" mt="xs">
              <Button component={Link} to={doctorPage} variant="light">
                {t('review.backToDoctor')}
              </Button>
              <Button component={Link} to="/" variant="subtle">
                {t('review.searchAgain')}
              </Button>
            </Group>
          </Alert>
        )}
        {retriable && <ErrorNotice error={book.error} onRetry={confirm} />}

        <Grid gap="lg">
          <Grid.Col span={{ base: 12, md: 7 }}>
            <Stack gap="md">
              {summary ? <AppointmentSummary data={summary} /> : <Skeleton height={180} />}
              <Card withBorder padding="md">
                <Stack gap={4}>
                  <Title order={2} fz="lg">
                    {t('review.bookingFor')}
                  </Title>
                  {profile.data ? (
                    <>
                      <Text>
                        <Name>{profile.data.firstName}</Name> <Name>{profile.data.familyName}</Name>
                      </Text>
                      {profile.data.phone && (
                        <Text size="sm" c="dimmed">
                          <Ltr>{profile.data.phone}</Ltr>
                        </Text>
                      )}
                    </>
                  ) : profile.isError ? (
                    <ErrorNotice error={profile.error} onRetry={() => void profile.refetch()} />
                  ) : (
                    <Skeleton height={40} />
                  )}
                </Stack>
              </Card>
              {isHome && (
                <Textarea label={t('guest.address')} required maxLength={200} autosize minRows={2} value={address} onChange={(e) => setAddress(e.currentTarget.value)} error={addressError} />
              )}
            </Stack>
          </Grid.Col>
          <Grid.Col span={{ base: 12, md: 5 }}>
            {offering && (
              <Card withBorder padding="md">
                <Stack gap="sm">
                  <Title order={2} fz="lg">
                    {t('review.before')}
                  </Title>
                  <PolicyText windowHours={offering.cancellationWindowHours} modificationPolicy={offering.modificationPolicy} />
                  <Button component={Link} to={changeTime} variant="subtle" style={{ alignSelf: 'flex-start' }}>
                    {t('guest.changeTime')}
                  </Button>
                  {wide && confirmButton}
                </Stack>
              </Card>
            )}
          </Grid.Col>
        </Grid>
      </Stack>

      {!wide && (
        <div className={classes.bar}>
          <Group justify="space-between" wrap="nowrap" gap="md">
            <Text fw={600}>
              <Ltr>{formatDate(choice.start)}</Ltr> · <Ltr>{formatTime(choice.start)}</Ltr>
            </Text>
            {confirmButton}
          </Group>
        </div>
      )}
    </Container>
  );
}
