import { useRef, useState } from 'react';
import { Alert, Anchor, Button, Card, Container, Skeleton, Stack, Text, TextInput, Textarea, Title } from '@mantine/core';
import { useForm } from '@mantine/form';
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { usePublicDoctor } from '../api/doctor';
import { useBookAsGuest, useGuestOtpStart, useGuestOtpVerify } from '../api/booking';
import { choiceSearch, readChoice, summaryFromDoctor } from '../lib/summary';
import { looksLikeAlgerianMobile, maskPhone } from '../lib/phone';
import { AppointmentSummary } from '../../appointments/components/AppointmentSummary';
import { PolicyText } from '../../appointments/components/PolicyText';
import { OtpCodeStep } from '../../../shared/ui/OtpCodeStep';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { applyFieldErrors } from '../../../shared/ui/formErrors';
import { ApiError } from '../../../shared/api/errors';
import { useIdempotencyKey } from '../../../shared/lib/idempotency';
import { useSession } from '../../../shared/hooks/useSession';
import { NotFoundPage } from '../../errors/NotFoundPage';
import { errorMessage } from '../../../shared/lib/errorMessage';

type Values = { firstName: string; familyName: string; phone: string; email: string; patientAddress: string };
type Challenge = { challengeId: string; maskedPhone: string; resendAvailableAt: string };

/** Errors that send the visitor back to the doctor page with fresh times. */
const BACK_TO_DOCTOR = ['SLOT_TAKEN', 'SLOT_NOT_AVAILABLE', 'LEAD_TIME_NOT_MET', 'DOCTOR_NOT_BOOKABLE', 'MINIMUM_LEVEL_NOT_MET'];

/** GST-01: guest details, then the code. "Verify and book" runs the verify call and then the booking call (W-10). */
export default function GuestBookingPage() {
  const { t } = useTranslation('booking');
  const navigate = useNavigate();
  const [sp] = useSearchParams();
  const slug = sp.get('doctor') ?? '';
  const choice = readChoice(sp);
  const { account } = useSession();
  const doctor = usePublicDoctor(slug);
  const key = useIdempotencyKey();

  const [step, setStep] = useState<1 | 2>(1);
  const [challenge, setChallenge] = useState<Challenge | null>(null);
  const [proof, setProof] = useState<string | null>(null);
  const [verifyError, setVerifyError] = useState<unknown>(null);
  const [activeExists, setActiveExists] = useState(false);
  const [banner, setBanner] = useState<string | null>(null);
  const start = useGuestOtpStart();
  const verify = useGuestOtpVerify();
  const book = useBookAsGuest(slug);
  const sendCodeRef = useRef<() => void>(() => {});

  const d = doctor.data;
  const offering = d?.offerings.find((o) => o.id === choice.offeringId);
  const isHome = offering?.type === 'HOME';

  const form = useForm<Values>({
    initialValues: { firstName: '', familyName: '', phone: '', email: '', patientAddress: '' },
    transformValues: (v) => ({ ...v, firstName: v.firstName.trim(), familyName: v.familyName.trim(), email: v.email.trim(), patientAddress: v.patientAddress.trim() }),
    validate: {
      firstName: (v) => (!v.trim() ? t('shared:fieldErrors.REQUIRED') : v.trim().length > 60 ? t('shared:fieldErrors.TOO_LONG') : null),
      familyName: (v) => (!v.trim() ? t('shared:fieldErrors.REQUIRED') : v.trim().length > 60 ? t('shared:fieldErrors.TOO_LONG') : null),
      phone: (v) => (!v.trim() ? t('shared:fieldErrors.REQUIRED') : !looksLikeAlgerianMobile(v) ? t('shared:fieldErrors.PHONE_NOT_ACCEPTED') : null),
      email: (v) => (v.trim() && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v.trim()) ? t('shared:fieldErrors.INVALID_FORMAT') : v.length > 254 ? t('shared:fieldErrors.TOO_LONG') : null),
      patientAddress: (v) => (isHome && !v.trim() ? t('form.addressRequired') : v.trim().length > 200 ? t('shared:fieldErrors.TOO_LONG') : null),
    },
  });

  // A visitor who logged in meanwhile continues on PAT-01.
  if (account?.role === 'PATIENT') return <Navigate to={{ pathname: '/booking/review', search: choiceSearch(choice, { doctor: slug }) }} replace />;
  if (!slug || (choice.offeringId == null) || !choice.start) return <Navigate to={slug ? `/doctors/${slug}` : '/'} replace />;
  if (doctor.isError) return doctor.error instanceof ApiError && doctor.error.status === 404 ? <NotFoundPage /> : <Container size="xs" py="xl"><ErrorNotice error={doctor.error} onRetry={() => void doctor.refetch()} /></Container>;
  if (doctor.isLoading || !d) {
    return (
      <Container size="xs" py="xl">
        <Skeleton height={240} />
      </Container>
    );
  }
  if (!offering) return <Navigate to={`/doctors/${slug}`} replace />;

  const summary = summaryFromDoctor(d, offering.id, choice.typeId, choice.start, isHome ? form.values.patientAddress : null);
  const doctorPage = `/doctors/${slug}`;
  const backToDoctor = (code?: string) => navigate({ pathname: doctorPage, search: choiceSearch({ ...choice, start: null }) }, { state: { code } });

  const sendCode = () => {
    setVerifyError(null);
    start.mutate(form.values.phone, {
      onSuccess: (c) => {
        setChallenge({ challengeId: c.challengeId, maskedPhone: c.maskedPhone, resendAvailableAt: c.resendAvailableAt });
        setProof(null);
        setStep(2);
      },
      onError: (e) => {
        if (applyFieldErrors(form, e)) return;
        // A reload within 60 seconds: the server says a code is already out; carry on at step 2 with its countdown.
        if (e instanceof ApiError && e.code === 'OTP_RESEND_TOO_SOON' && typeof e.params.maskedPhone === 'string') {
          setChallenge({ challengeId: '', maskedPhone: e.params.maskedPhone, resendAvailableAt: String(e.params.resendAvailableAt) });
        }
      },
    });
  };
  sendCodeRef.current = sendCode;

  const submitDetails = form.onSubmit(() => sendCode());

  const runBooking = (otpProof: string) => {
    const v = form.getTransformedValues();
    book.mutate(
      {
        offeringId: offering.id,
        consultationTypeId: choice.typeId,
        startAt: choice.start!,
        patientAddress: isHome ? v.patientAddress : null,
        idempotencyKey: key.get(),
        firstName: v.firstName,
        familyName: v.familyName,
        phone: v.phone,
        email: v.email || null,
        otpProof,
      },
      {
        onSuccess: (res) => navigate(`/booking/confirmation?id=${res.appointment.id}`, { state: { booking: res, phone: maskPhone(form.values.phone) }, replace: true }),
        onError: (e) => {
          const code = e instanceof ApiError ? e.code : undefined;
          if (code && BACK_TO_DOCTOR.includes(code)) return backToDoctor(code);
          if (code === 'GUEST_ACTIVE_APPOINTMENT_EXISTS') return setActiveExists(true);
          if (code === 'OTP_PROOF_INVALID') {
            // "Your code expired; we'll send a new one": step 2 again, details kept.
            setProof(null);
            setBanner(t('shared:errors.OTP_PROOF_INVALID'));
            return sendCodeRef.current();
          }
          if (code === 'VALIDATION_FAILED') {
            // A step 1 field error that arrives later goes back to step 1, other values kept.
            applyFieldErrors(form, e);
            setStep(1);
          }
        },
      },
    );
  };

  const onVerifyAndBook = (code: string) => {
    setVerifyError(null);
    setBanner(null);
    if (proof) return runBooking(proof);
    verify.mutate(
      { challengeId: challenge!.challengeId, code },
      {
        onSuccess: (r) => {
          setProof(r.otpProof);
          runBooking(r.otpProof);
        },
        onError: (e) => setVerifyError(e),
      },
    );
  };

  const loginReturn = encodeURIComponent(`${doctorPage}${choiceSearch(choice)}`);
  const bookingBlocking = book.error instanceof ApiError && !['VALIDATION_FAILED', 'OTP_PROOF_INVALID', ...BACK_TO_DOCTOR, 'GUEST_ACTIVE_APPOINTMENT_EXISTS'].includes(book.error.code ?? '');

  return (
    <Container size="xs" py="xl" style={{ maxWidth: 'var(--narrow-column)' }}>
      <Stack gap="lg">
        <Title order={1} fz="h2">
          {step === 1 ? t('guest.title') : t('guest.codeTitle')}
        </Title>
        {summary && <AppointmentSummary data={summary} />}

        {activeExists && (
          <Card withBorder padding="md" role="alert">
            <Stack gap="xs">
              <Text fw={600}>{t('shared:errors.GUEST_ACTIVE_APPOINTMENT_EXISTS')}</Text>
              <Text size="sm">{t('guest.activeExistsBody')}</Text>
              <Button component={Link} to={`/login?returnTo=${loginReturn}`} variant="light" style={{ minHeight: 'var(--touch-target)' }}>
                {t('guest.haveAccount')}
              </Button>
            </Stack>
          </Card>
        )}

        {step === 1 ? (
          <form onSubmit={submitDetails} noValidate>
            <Stack gap="md">
              <TextInput label={t('guest.firstName')} required maxLength={60} autoComplete="given-name" {...form.getInputProps('firstName')} />
              <TextInput label={t('guest.familyName')} required maxLength={60} autoComplete="family-name" {...form.getInputProps('familyName')} />
              <TextInput
                label={t('guest.phone')}
                description={t('guest.phoneHelp')}
                required
                type="tel"
                inputMode="tel"
                autoComplete="tel"
                dir="ltr"
                {...form.getInputProps('phone')}
                styles={{ input: { textAlign: 'start' } }}
              />
              <TextInput label={t('guest.email')} description={t('guest.emailHelp')} type="email" inputMode="email" autoComplete="email" maxLength={254} dir="ltr" {...form.getInputProps('email')} />
              {isHome && <Textarea label={t('guest.address')} required maxLength={200} autosize minRows={2} {...form.getInputProps('patientAddress')} />}

              <PolicyText windowHours={offering.cancellationWindowHours} modificationPolicy={offering.modificationPolicy} />
              {start.error && !(start.error instanceof ApiError && start.error.fieldErrors.length > 0) && <ErrorNotice error={start.error} />}
              <Button type="submit" size="md" loading={start.isPending} style={{ minHeight: 'var(--touch-target)' }}>
                {t('guest.sendCode')}
              </Button>
              <Anchor component={Link} to={`/login?returnTo=${loginReturn}`} ta="center">
                {t('guest.haveAccount')}
              </Anchor>
              <Anchor component={Link} to={{ pathname: doctorPage, search: choiceSearch(choice) }} ta="center">
                {t('guest.changeTime')}
              </Anchor>
            </Stack>
          </form>
        ) : (
          challenge && (
            <Stack gap="md">
              {banner && (
                <Alert color="yellow" role="status">
                  {banner}
                </Alert>
              )}
              <OtpCodeStep
                maskedPhone={form.values.phone.trim() ? maskPhone(form.values.phone) : challenge.maskedPhone}
                resendAvailableAt={challenge.resendAvailableAt}
                submitLabel={t('guest.verifyAndBook')}
                pending={verify.isPending || book.isPending}
                error={verifyError}
                resending={start.isPending}
                resendError={start.error}
                onSubmit={onVerifyAndBook}
                onResend={sendCode}
                onChangeNumber={() => {
                  setStep(1);
                  setVerifyError(null);
                }}
                onCodeEdited={() => setVerifyError(null)}
              />
              {bookingBlocking && (
                <Alert color="red" role="alert">
                  {errorMessage(book.error)}
                </Alert>
              )}
            </Stack>
          )
        )}
      </Stack>
    </Container>
  );
}
