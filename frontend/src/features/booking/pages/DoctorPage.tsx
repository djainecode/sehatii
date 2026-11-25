import { useEffect, useState } from 'react';
import { Anchor, Container, Grid, Skeleton, Stack } from '@mantine/core';
import { IconArrowLeft } from '@tabler/icons-react';
import { useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { usePublicDoctor } from '../api/doctor';
import { BookingPanel } from '../components/BookingPanel';
import { DoctorProfile } from '../components/DoctorProfile';
import { choiceSearch, readChoice, type Choice } from '../lib/summary';
import { DoctorCard } from '../../../shared/ui/DoctorCard';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { NotFoundPage } from '../../errors/NotFoundPage';
import { ApiError } from '../../../shared/api/errors';
import { useSession } from '../../../shared/hooks/useSession';

/** SHR-03: doctor page and booking panel. The chosen time lives in the address so login can return to it. */
export default function DoctorPage() {
  const { slug = '' } = useParams();
  const { t } = useTranslation('booking');
  const navigate = useNavigate();
  const location = useLocation();
  const [sp, setSp] = useSearchParams();
  const { account } = useSession();
  const doctor = usePublicDoctor(slug);
  const choice = readChoice(sp);

  // Coming back from GST-01 / PAT-01 with a refusal (SLOT_TAKEN ...): say so, with fresh times.
  const cameBack = (location.state as { code?: string } | null)?.code;
  const [notice, setNotice] = useState<string | null>(cameBack ? t(`shared:errors.${cameBack}`, { defaultValue: '' }) || null : null);

  // Robots meta: "index" under exposure (c), "noindex" otherwise.
  useEffect(() => {
    const meta = document.createElement('meta');
    meta.name = 'robots';
    meta.content = doctor.data?.indexable ? 'index' : 'noindex';
    document.head.appendChild(meta);
    return () => {
      meta.remove();
    };
  }, [doctor.data?.indexable]);

  const setChoice = (next: Choice) => {
    if (choice.start && !next.start && (next.typeId !== choice.typeId || next.offeringId !== choice.offeringId)) {
      setNotice(t('panel.timeDropped'));
    } else if (next.start) setNotice(null);
    setSp(choiceSearch(next).slice(1), { replace: true });
  };

  const goBack = () => (window.history.state?.idx > 0 ? navigate(-1) : navigate('/search'));

  if (doctor.isError) {
    if (doctor.error instanceof ApiError && doctor.error.status === 404) return <NotFoundPage />;
    return (
      <Container size="sm" py="xl">
        <ErrorNotice error={doctor.error} onRetry={() => void doctor.refetch()} />
      </Container>
    );
  }
  if (doctor.isLoading || !doctor.data) {
    return (
      <Container size="lg" py="lg">
        <Stack gap="md" aria-busy="true">
          <Skeleton height={96} />
          <Skeleton height={48} />
          <Skeleton height={240} />
        </Stack>
      </Container>
    );
  }

  const d = doctor.data;
  const phoneOnly = d.booking.mode === 'PHONE_ONLY' || d.card.phoneOnly;

  const onContinue = () => {
    const dest = account?.role === 'PATIENT' ? '/booking/review' : '/booking/guest';
    navigate({ pathname: dest, search: choiceSearch(choice, { doctor: slug }) });
  };

  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        <Anchor component="button" type="button" onClick={goBack} style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}>
          <DirIcon>
            <IconArrowLeft size={16} aria-hidden />
          </DirIcon>{' '}
          {t('page.backToResults')}
        </Anchor>
        <DoctorCard doctor={d.card} variant={phoneOnly ? 'contact' : 'header'} />
        <Grid gap="lg" align="flex-start">
          <Grid.Col span={{ base: 12, md: 7 }} order={{ base: 2, md: 1 }}>
            <DoctorProfile doctor={d} />
          </Grid.Col>
          {!phoneOnly && (
            <Grid.Col span={{ base: 12, md: 5 }} order={{ base: 1, md: 2 }}>
              <BookingPanel doctor={d} slug={slug} choice={choice} onChoice={setChoice} notice={notice} onContinue={onContinue} />
            </Grid.Col>
          )}
        </Grid>
      </Stack>
    </Container>
  );
}
