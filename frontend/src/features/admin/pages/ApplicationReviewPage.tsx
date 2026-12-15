import { useState } from 'react';
import {
  Alert,
  Anchor,
  Box,
  Button,
  Card,
  Container,
  Grid,
  Group,
  List,
  Loader,
  Modal,
  Skeleton,
  Stack,
  Text,
  Title,
} from '@mantine/core';
import { IconAlertTriangle, IconChevronLeft, IconCircleCheck, IconCircleX, IconDownload, IconEye } from '@tabler/icons-react';
import { Link, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  applicationDocumentUrl,
  useDocumentBlobUrl,
  useApplication,
  useApproveApplication,
  useRejectApplication,
  useResendSetupLink,
  useWithdrawApplication,
  type ApplicationDetail,
} from '../api/applications';
import { ApplicationStatusBadge, SetupBadge } from '../components/ApplicationStatusBadge';
import { ApiError } from '../../../shared/api/errors';
import { FEATURES } from '../../../shared/lib/features';
import { ConfirmSheet } from '../../../shared/ui/ConfirmSheet';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { NotFoundPage } from '../../../shared/ui/SystemPages';
import { Ltr, Name } from '../../../shared/ui/Ltr';
import { useSavedToast } from '../../../shared/ui/SavedToast';
import { formatBytes } from '../../../shared/ui/FileUploadField';
import { formatDate, formatTime } from '../../../shared/lib/format';
import { useIsWide } from '../../../shared/lib/useIsWide';

const REASON_MAX = 500;

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <Group gap="sm" wrap="nowrap" align="flex-start">
      <Text size="sm" c="dimmed" w={120} style={{ flexShrink: 0 }}>
        {label}
      </Text>
      <Text size="sm" style={{ minWidth: 0, overflowWrap: 'anywhere' }}>
        {children}
      </Text>
    </Group>
  );
}

function Check({ ok, okText, failText }: { ok: boolean; okText: string; failText: string }) {
  return (
    <List.Item icon={ok ? <IconCircleCheck size={18} color="var(--mantine-color-teal-7)" aria-hidden /> : <IconCircleX size={18} color="var(--mantine-color-red-7)" aria-hidden />}>
      <Text size="sm" fw={ok ? 400 : 600} c={ok ? undefined : 'red.8'}>
        {ok ? okText : failText}
      </Text>
    </List.Item>
  );
}

/** The document: PDF inline, image as it is, with Download. After 30 days: a dashed box with the removal date (W-80). */
function DocumentViewer({ app, inline }: { app: ApplicationDetail; inline: boolean }) {
  const { t } = useTranslation('admin');
  const [open, setOpen] = useState(false);
  const doc = app.document;
  const url = applicationDocumentUrl(app.id, doc.id);
  const isPdf = doc.contentType === 'application/pdf';
  const pdf = useDocumentBlobUrl(app.id, doc.id, isPdf && !doc.removedAt);

  if (doc.removedAt) {
    return (
      <Box p="md" style={{ border: '1px dashed var(--mantine-color-default-border)', borderRadius: 'var(--mantine-radius-md)' }}>
        <Text size="sm" fw={600}>
          {t('review.removedOn')} <Ltr>{formatDate(doc.removedAt)}</Ltr>
        </Text>
        <Text size="sm" c="dimmed">
          {t('review.removedKept')}
        </Text>
      </Box>
    );
  }

  const viewer = isPdf ? (
    pdf.blobUrl ? (
      <iframe src={pdf.blobUrl} title={doc.name} style={{ inlineSize: '100%', blockSize: inline ? '70vh' : '85vh', border: 0 }} />
    ) : pdf.failed ? (
      <Text size="sm" c="dimmed">
        {t('review.previewFailed')}
      </Text>
    ) : (
      <Loader size="sm" />
    )
  ) : (
    <img src={url} alt={doc.name} style={{ maxInlineSize: '100%', display: 'block' }} />
  );

  return (
    <Stack gap="sm">
      <Group justify="space-between" wrap="wrap" gap="xs">
        <Text size="sm" style={{ overflowWrap: 'anywhere' }}>
          <Ltr>{doc.name}</Ltr> · <Ltr>{isPdf ? 'PDF' : doc.contentType.replace('image/', '').toUpperCase()}</Ltr> · <Ltr>{formatBytes(doc.size)}</Ltr>
        </Text>
        <Group gap="xs">
          {!inline && (
            <Button variant="default" leftSection={<IconEye size={16} aria-hidden />} onClick={() => setOpen(true)} style={{ minHeight: 'var(--touch-target)' }}>
              {t('review.view')}
            </Button>
          )}
          <Button component="a" href={url} download={doc.name} variant="default" leftSection={<IconDownload size={16} aria-hidden />} style={{ minHeight: 'var(--touch-target)' }}>
            {t('review.download')}
          </Button>
        </Group>
      </Group>
      {/* The viewer is not mirrored in right-to-left. */}
      {inline && <div dir="ltr">{viewer}</div>}
      <Modal opened={open} onClose={() => setOpen(false)} fullScreen title={doc.name}>
        <div dir="ltr">{viewer}</div>
      </Modal>
    </Stack>
  );
}

/** ADM-03: application review, /admin/applications/:id. Approve (no dialog), Reject (reason), Mark withdrawn (confirm). */
export default function ApplicationReviewPage() {
  const { t } = useTranslation('admin');
  const { id: rawId } = useParams();
  const id = Number(rawId);
  const wide = useIsWide();
  const q = useApplication(Number.isInteger(id) && id > 0 ? id : undefined);
  const approve = useApproveApplication(id);
  const reject = useRejectApplication(id);
  const withdraw = useWithdrawApplication(id);
  const resend = useResendSetupLink(id);
  const toast = useSavedToast();
  const [rejectOpen, setRejectOpen] = useState(false);
  const [withdrawOpen, setWithdrawOpen] = useState(false);

  // Someone decided first: refresh the page and say so.
  const notPending = [approve.error, reject.error, withdraw.error].find((e) => e instanceof ApiError && e.code === 'APPLICATION_NOT_PENDING');
  const onDecisionError = (e: unknown) => {
    if (e instanceof ApiError && e.code === 'APPLICATION_NOT_PENDING') {
      setRejectOpen(false);
      setWithdrawOpen(false);
      void q.refetch();
    }
  };

  if (!Number.isInteger(id) || id <= 0) return <NotFoundPage />;
  if (q.error instanceof ApiError && q.error.status === 404) return <NotFoundPage />;

  const back = (
    <Anchor component={Link} to="/admin/applications" size="sm">
      <DirIcon>
        <IconChevronLeft size={14} aria-hidden />
      </DirIcon>{' '}
      {t('review.back')}
    </Anchor>
  );

  if (q.isLoading) {
    return (
      <Container size="lg" py="lg">
        <Stack gap="md" aria-busy="true" aria-label={t('loading')}>
          {back}
          <Skeleton height={32} width="50%" />
          <Skeleton height={220} />
          <Skeleton height={120} />
        </Stack>
      </Container>
    );
  }
  if (q.error || !q.data) {
    return (
      <Container size="lg" py="lg">
        <Stack gap="md">
          {back}
          <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />
        </Stack>
      </Container>
    );
  }

  const app = q.data;
  const submitted = app.status === 'SUBMITTED';
  const checksOk = app.checks.emailFree && app.checks.phoneFree && app.checks.licenceFree;
  const approveRefusal = approve.error instanceof ApiError && ['EMAIL_TAKEN', 'PHONE_TAKEN', 'LICENCE_NUMBER_TAKEN'].includes(approve.error.code) ? approve.error.code : null;
  const pending = approve.isPending || reject.isPending || withdraw.isPending;

  const applicant = (
    <Card withBorder padding="lg">
      <Stack gap="xs">
        <Title order={2} fz="h4">
          {t('review.applicant')}
        </Title>
        <Row label={t('field.email')}>
          <Ltr>{app.email}</Ltr>
        </Row>
        <Row label={t('field.phone')}>
          <Ltr>{app.phone}</Ltr>
        </Row>
        <Row label={t('field.specialty')}>{app.specialty.label}</Row>
        <Row label={t('field.licenceNumber')}>
          <Ltr>{app.licenceNumber}</Ltr>
        </Row>
        <Row label={t('field.wilaya')}>{app.wilaya.label}</Row>
        {app.message && <Row label={t('field.message')}>{app.message}</Row>}
        {app.decidedAt && (
          <Row label={t('review.decided')}>
            <Ltr>{formatDate(app.decidedAt)}</Ltr>
            {app.decidedBy && (
              <>
                {' · '}
                <Ltr>{app.decidedBy}</Ltr>
              </>
            )}
          </Row>
        )}
        {app.rejectionReason && <Row label={t('review.reason')}>{app.rejectionReason}</Row>}
      </Stack>
    </Card>
  );

  const checks = (
    <Card withBorder padding="lg">
      <Stack gap="xs">
        <Title order={2} fz="h4">
          {t('review.checks')}
        </Title>
        <List spacing="xs" center>
          <Check ok={app.checks.emailFree} okText={t('review.emailFree')} failText={t('review.emailTaken')} />
          <Check ok={app.checks.phoneFree} okText={t('review.phoneFree')} failText={t('review.phoneTaken')} />
          <Check ok={app.checks.licenceFree} okText={t('review.licenceFree')} failText={t('review.licenceTaken')} />
        </List>
      </Stack>
    </Card>
  );

  const document = (
    <Card withBorder padding="lg">
      <Stack gap="xs">
        <Title order={2} fz="h4">
          {t('review.document')}
        </Title>
        <DocumentViewer app={app} inline={wide} />
      </Stack>
    </Card>
  );

  const setup =
    app.status === 'APPROVED' && app.setup?.pending ? (
      <Card withBorder padding="lg">
        <Stack gap="xs">
          <Group gap="xs">
            <Title order={2} fz="h4">
              {t('review.setupTitle')}
            </Title>
            <SetupBadge expiresAt={app.setup.expiresAt} />
          </Group>
          {app.setup.sentAt && (
            <Text size="sm">
              {t('review.linkSentOn')} <Ltr>{formatDate(app.setup.sentAt)}</Ltr>
              {app.setup.expiresAt && (
                <>
                  {' · '}
                  {t('review.expiresOn')} <Ltr>{formatDate(app.setup.expiresAt)}</Ltr>
                </>
              )}
            </Text>
          )}
          {resend.error ? <ErrorNotice error={resend.error} /> : null}
          {FEATURES.setupLinkResend && app.accountId !== null && (
            <Button
              variant="light"
              loading={resend.isPending}
              onClick={() => resend.mutate(app.accountId!, { onSuccess: () => toast.show(t('review.linkSent')) })}
              style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}
            >
              {t('review.resend')}
            </Button>
          )}
          {FEATURES.setupLinkResend && (
            <Text size="xs" c="dimmed">
              {t('review.resendHelp')}
            </Text>
          )}
        </Stack>
      </Card>
    ) : null;

  const decisionBar = submitted ? (
    <Stack gap="sm">
      {approveRefusal && (
        <Alert color="red" icon={<IconAlertTriangle aria-hidden />} title={t('review.refusedTitle')} role="alert">
          {t(`review.refused.${approveRefusal}`)}
        </Alert>
      )}
      {approve.error && !approveRefusal && !notPending ? <ErrorNotice error={approve.error} /> : null}
      {/* The primary action is last, so in Arabic it ends up on the left. */}
      <Group justify="flex-end" gap="sm" wrap="wrap">
        {FEATURES.applicationWithdrawal && (
          <Button variant="subtle" color="gray" disabled={pending} onClick={() => setWithdrawOpen(true)} style={{ minHeight: 'var(--touch-target)' }}>
            {t('review.withdraw')}
          </Button>
        )}
        <Button variant="outline" color="red" disabled={pending} onClick={() => setRejectOpen(true)} style={{ minHeight: 'var(--touch-target)' }}>
          {t('review.reject')}
        </Button>
        <Button
          loading={approve.isPending}
          disabled={pending || !checksOk}
          onClick={() => approve.mutate(undefined, { onError: onDecisionError })}
          style={{ minHeight: 'var(--touch-target)' }}
        >
          {t('review.approve')}
        </Button>
      </Group>
    </Stack>
  ) : null;

  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        {back}
        <Group justify="space-between" align="center" wrap="wrap" gap="xs">
          <Title order={1} fz="h2">
            <Name>{app.firstName}</Name> <Name>{app.familyName}</Name>
          </Title>
          <Group gap="xs">
            <ApplicationStatusBadge status={app.status} />
            <Text size="sm" c="dimmed">
              {t('review.sentOn')} <Ltr>{`${formatDate(app.submittedAt)} ${formatTime(app.submittedAt)}`}</Ltr>
            </Text>
          </Group>
        </Group>

        {notPending ? (
          <Alert color="blue" role="status">
            {t('review.notPending')}
          </Alert>
        ) : null}

        {wide ? (
          <Grid gap="lg">
            <Grid.Col span={6}>
              <Stack gap="md">
                {applicant}
                {checks}
                {setup}
              </Stack>
            </Grid.Col>
            <Grid.Col span={6}>{document}</Grid.Col>
          </Grid>
        ) : (
          <Stack gap="md">
            {applicant}
            {document}
            {checks}
            {setup}
          </Stack>
        )}

        {decisionBar}
      </Stack>

      <ConfirmSheet
        opened={rejectOpen}
        onClose={() => setRejectOpen(false)}
        title={t('review.rejectTitle')}
        context={t('review.rejectContext')}
        reason={{ label: t('review.rejectReason'), helper: t('review.rejectHelper', { max: REASON_MAX }), maxLength: REASON_MAX }}
        keepLabel={t('review.cancel')}
        confirmLabel={t('review.reject')}
        pending={reject.isPending}
        error={reject.error && !notPending ? reject.error : null}
        onConfirm={(reason) => reject.mutate(reason ?? '', { onSuccess: () => setRejectOpen(false), onError: onDecisionError })}
      />
      <ConfirmSheet
        opened={withdrawOpen}
        onClose={() => setWithdrawOpen(false)}
        title={t('review.withdrawTitle')}
        context={t('review.withdrawContext')}
        keepLabel={t('review.cancel')}
        confirmLabel={t('review.withdraw')}
        pending={withdraw.isPending}
        error={withdraw.error && !notPending ? withdraw.error : null}
        onConfirm={() => withdraw.mutate(undefined, { onSuccess: () => setWithdrawOpen(false), onError: onDecisionError })}
      />
      {toast.node}
    </Container>
  );
}
