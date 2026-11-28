import { useEffect, useRef, useState } from 'react';
import { Alert, Anchor, Button, Card, Container, Skeleton, Stack, Text, TextInput, Title } from '@mantine/core';
import { useLocation, useNavigate, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useAppointment, useGuestManageStart, useGuestManageVerify } from '../api/appointments';
import { AppointmentDetail } from '../components/AppointmentDetail';
import { OtpStep } from '../../../shared/ui/OtpStep';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { EmptyState } from '../../../shared/ui/EmptyState';
import { NotFoundPage } from '../../../shared/ui/SystemPages';
import { ApiError } from '../../../shared/api/errors';

type GateState = { t?: string; intent?: 'cancel' | 'reschedule'; newManageUrl?: string; openCancel?: boolean } | null;
type Challenge = { challengeId: string; maskedPhone: string; resendAvailableAt: string };

/** Reads /m#t=<token>&intent=... once, moves it into this tab's history entry and removes it from the address bar. */
function useGateToken() {
  const location = useLocation();
  const navigate = useNavigate();
  const state = location.state as GateState;
  const fromHash = (() => {
    const p = new URLSearchParams(location.hash.replace(/^#/, ''));
    const tok = p.get('t');
    const intent = p.get('intent');
    return tok ? { t: tok, intent: intent === 'cancel' || intent === 'reschedule' ? intent : undefined } : null;
  })();
  useEffect(() => {
    if (fromHash) navigate({ pathname: location.pathname }, { replace: true, state: { ...state, ...fromHash } });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [location.hash]);
  return { token: fromHash?.t ?? state?.t, intent: fromHash?.intent ?? state?.intent };
}

/** GST-02, step 1 at /m: the gate. The link alone proves nothing, so no detail is shown before the code is accepted. */
export function GuestGatePage() {
  const { t } = useTranslation('appointments');
  const navigate = useNavigate();
  const { token, intent } = useGateToken();
  const start = useGuestManageStart();
  const verify = useGuestManageVerify();
  const [challenge, setChallenge] = useState<Challenge | null>(null);
  const [verifyError, setVerifyError] = useState<unknown>(null);
  const sent = useRef(false);

  const send = () => {
    if (!token) return;
    start.mutate(token, {
      onSuccess: (c) => setChallenge({ challengeId: c.challengeId, maskedPhone: c.maskedPhone, resendAvailableAt: c.resendAvailableAt }),
      onError: (e) => {
        // A reload within 60 seconds: a code is already out; use the masked phone and countdown from the 429.
        if (e instanceof ApiError && e.code === 'OTP_RESEND_TOO_SOON' && typeof e.params.maskedPhone === 'string') {
          setChallenge((c) => ({ challengeId: c?.challengeId ?? '', maskedPhone: String(e.params.maskedPhone), resendAvailableAt: String(e.params.resendAvailableAt) }));
        }
      },
    });
  };

  // The code is sent when the page opens (a POST, never a GET).
  useEffect(() => {
    if (token && !sent.current) {
      sent.current = true;
      send();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [token]);

  if (!token) {
    return (
      <Container size="xs" py="xl">
        <EmptyState title={t('gate.noLinkTitle')} body={t('gate.noLinkBody')} />
      </Container>
    );
  }
  if (start.error instanceof ApiError && (start.error.code === 'LINK_INVALID' || start.error.status === 404)) {
    // SHR-09 link-invalid variant (the lead's screen); this is the stand-in.
    return (
      <Container size="xs" py="xl">
        <EmptyState title={t('gate.invalidTitle')} body={t('common:errors.LINK_INVALID')} />
      </Container>
    );
  }

  return (
    <Container size="xs" py="xl" style={{ maxWidth: 'var(--narrow-column)' }}>
      <Stack gap="lg">
        <Title order={1} fz="h2">
          {t('gate.title')}
        </Title>
        {challenge ? (
          <>
            {challenge.challengeId === '' && (
              <Alert color="blue" role="status">
                {t('gate.alreadySent')}
              </Alert>
            )}
            <OtpStep
              maskedPhone={challenge.maskedPhone}
              resendAvailableAt={challenge.resendAvailableAt}
              submitLabel={t('gate.continue')}
              pending={verify.isPending}
              error={verifyError}
              resending={start.isPending}
              resendError={start.error}
              onSubmit={(code) =>
                verify.mutate(
                  { challengeId: challenge.challengeId, code },
                  {
                    onSuccess: (r) => {
                      const base = `/m/appointments/${r.appointmentId}`;
                      navigate(intent === 'reschedule' ? `${base}/reschedule` : base, { replace: true, state: { t: token, intent, openCancel: intent === 'cancel' } });
                    },
                    onError: setVerifyError,
                  },
                )
              }
              onResend={send}
              onChangeNumber={() => navigate('/')}
              onCodeEdited={() => setVerifyError(null)}
            />
          </>
        ) : start.isError ? (
          <ErrorNotice error={start.error} onRetry={send} />
        ) : (
          <Skeleton height={180} aria-busy="true" />
        )}
      </Stack>
    </Container>
  );
}

/** GST-02, step 2 at /m/appointments/:id, authorised by the guest session cookie. */
export default function GuestManagePage() {
  const { t } = useTranslation('appointments');
  const { id } = useParams();
  const n = Number(id);
  const location = useLocation();
  const navigate = useNavigate();
  const state = location.state as GateState;
  const q = useAppointment('guest', Number.isFinite(n) ? n : undefined);
  const [savedLink, setSavedLink] = useState(false);
  const [copied, setCopied] = useState(false);

  const gate = () => navigate('/m', { replace: true, state: { t: state?.t, intent: state?.intent } });

  // Leaving before the new link is saved asks to confirm.
  const pendingLink = !!state?.newManageUrl && !savedLink;
  useEffect(() => {
    if (!pendingLink) return;
    const h = (e: BeforeUnloadEvent) => e.preventDefault();
    window.addEventListener('beforeunload', h);
    return () => window.removeEventListener('beforeunload', h);
  }, [pendingLink]);

  if (!Number.isFinite(n) || (q.error instanceof ApiError && q.error.status === 404)) return <NotFoundPage />;
  if (q.error instanceof ApiError && (q.error.code === 'GUEST_SESSION_EXPIRED' || q.error.status === 401)) {
    return (
      <Container size="xs" py="xl">
        <Stack gap="md" align="center">
          <EmptyState title={t('gate.sessionOverTitle')} body={t('common:errors.GUEST_SESSION_EXPIRED')} />
          <Button onClick={gate} style={{ minHeight: 'var(--touch-target)' }}>
            {t('gate.enterAgain')}
          </Button>
        </Stack>
      </Container>
    );
  }

  const newLink = state?.newManageUrl ? `sehatii.app/m#t=${state.newManageUrl.split('#t=')[1] ?? ''}` : null;

  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        <Title order={1} fz="h2">
          {t('detail.title')}
        </Title>
        {newLink && !savedLink && (
          <Card withBorder padding="md">
            <Stack gap="xs">
              <Text fw={600}>{t('gate.newLink')}</Text>
              <TextInput readOnly value={newLink} dir="ltr" aria-label={t('gate.newLink')} onFocus={(e) => e.currentTarget.select()} />
              <Button
                onClick={async () => {
                  try {
                    await navigator.clipboard.writeText(newLink);
                    setCopied(true);
                  } catch {
                    /* the field text is selectable */
                  }
                  setSavedLink(true);
                }}
                style={{ minHeight: 'var(--touch-target)' }}
              >
                {copied ? t('common:actions.copied') : t('common:actions.copy')}
              </Button>
              <Anchor component="button" type="button" onClick={() => setSavedLink(true)}>
                {t('gate.iSaved')}
              </Anchor>
            </Stack>
          </Card>
        )}
        {q.isLoading ? (
          <Skeleton height={260} aria-busy="true" />
        ) : q.isError ? (
          <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />
        ) : (
          q.data && (
            <AppointmentDetail
              kind="guest"
              appointment={q.data}
              refetch={() => void q.refetch()}
              rescheduleTo={`/m/appointments/${n}/reschedule`}
              appointmentPath={(i) => `/m/appointments/${i}`}
              openCancelOnMount={state?.openCancel}
              onGuestSessionExpired={gate}
            />
          )
        )}
      </Stack>
    </Container>
  );
}
