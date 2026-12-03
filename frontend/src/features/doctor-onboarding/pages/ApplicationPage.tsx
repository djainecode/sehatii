import { useEffect, useState } from 'react';
import { Alert, Anchor, Button, Card, Container, Grid, List, Select, Stack, Text, TextInput, Textarea, Title } from '@mantine/core';
import { useForm } from '@mantine/form';
import { IconCircleCheck, IconInfoCircle } from '@tabler/icons-react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useSession } from '../../../app/session';
import { useSpecialties, useSupportContact, useWilayas } from '../../search/api/reference';
import { useSubmitApplication } from '../api/useSubmitApplication';
import { FileUploadField } from '../../../shared/ui/FileUploadField';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { ForbiddenPage } from '../../../shared/ui/SystemPages';
import { Ltr } from '../../../shared/ui/Ltr';
import { applyFieldErrors } from '../../../shared/ui/formErrors';
import { ApiError } from '../../../shared/api/errors';
import { isAlgerianMobile } from '../../../shared/utils/phone';

const MESSAGE_MAX = 500;
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const LICENCE_RE = /^[A-Za-z0-9/ .-]+$/;

type Values = {
  firstName: string;
  familyName: string;
  email: string;
  phone: string;
  specialtyCode: string;
  licenceNumber: string;
  wilayaCode: string;
  document: File | null;
  message: string;
};

/** Moves the focus to the first field marked in error (CMP-11). */
function focusFirstError() {
  setTimeout(() => document.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus(), 0);
}

/** "What happens next": the side card on wide screens, the confirmation text on phones (DOC-01 C and D). */
function NextSteps({ supportEmail }: { supportEmail: string }) {
  const { t } = useTranslation('doctorOnboarding');
  return (
    <Stack gap="sm">
      <List type="ordered" spacing="xs">
        <List.Item>{t('next.review')}</List.Item>
        <List.Item>{t('next.email')}</List.Item>
        <List.Item>{t('next.setupLink')}</List.Item>
      </List>
      <Text size="sm" c="dimmed">
        {t('next.withdraw')} <Ltr>{supportEmail}</Ltr>. {t('next.again')}
      </Text>
    </Stack>
  );
}

/** DOC-01: practitioner application, /practitioners/apply. Public; a logged-in patient sees a banner. */
export default function ApplicationPage() {
  const { t } = useTranslation('doctorOnboarding');
  const { t: tc } = useTranslation();
  const { account } = useSession();
  const specialties = useSpecialties();
  const wilayas = useWilayas();
  const support = useSupportContact();
  const submit = useSubmitApplication();
  const [sent, setSent] = useState(false);
  const supportEmail = support.data?.supportEmail ?? 'support@sehatii.dz';

  const form = useForm<Values>({
    mode: 'controlled',
    initialValues: {
      firstName: '',
      familyName: '',
      email: '',
      phone: '',
      specialtyCode: '',
      licenceNumber: '',
      wilayaCode: '',
      document: null,
      message: '',
    },
    validate: {
      firstName: (v) => (v.trim() ? null : tc('fieldErrors.REQUIRED')),
      familyName: (v) => (v.trim() ? null : tc('fieldErrors.REQUIRED')),
      email: (v) => (!v.trim() ? tc('fieldErrors.REQUIRED') : EMAIL_RE.test(v.trim()) ? null : tc('fieldErrors.INVALID_FORMAT')),
      phone: (v) => (!v.trim() ? tc('fieldErrors.REQUIRED') : isAlgerianMobile(v) ? null : tc('fieldErrors.PHONE_NOT_ACCEPTED')),
      specialtyCode: (v) => (v ? null : tc('fieldErrors.REQUIRED')),
      licenceNumber: (v) => (!v.trim() ? tc('fieldErrors.REQUIRED') : LICENCE_RE.test(v.trim()) ? null : tc('fieldErrors.INVALID_FORMAT')),
      wilayaCode: (v) => (v ? null : tc('fieldErrors.REQUIRED')),
      document: (v) => (v ? null : tc('fieldErrors.REQUIRED')),
      message: (v) => (v.length <= MESSAGE_MAX ? null : tc('fieldErrors.TOO_LONG')),
    },
  });

  useEffect(() => {
    if (submit.error && applyFieldErrors(form, submit.error, tc)) focusFirstError();
    // The form object is stable for the page's life; only a new error re-runs this.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [submit.error]);

  // A logged-in doctor or admin may not apply (log 3): SHR-12 403.
  if (account && account.role !== 'PATIENT') return <ForbiddenPage />;

  const onSubmit = form.onSubmit(
    (v) =>
      submit.mutate(
        {
          firstName: v.firstName.trim(),
          familyName: v.familyName.trim(),
          email: v.email.trim(),
          phone: v.phone.trim(),
          specialtyCode: v.specialtyCode,
          licenceNumber: v.licenceNumber.trim(),
          wilayaCode: v.wilayaCode,
          message: v.message.trim() || undefined,
          document: v.document!,
        },
        { onSuccess: () => setSent(true) },
      ),
    focusFirstError,
  );

  // Errors that do not sit on a field (429, 500, network) show above the button.
  const fieldNames = Object.keys(form.values);
  const generalError =
    submit.error && !(submit.error instanceof ApiError && submit.error.fieldErrors.some((f) => fieldNames.includes(f.field)))
      ? submit.error
      : null;

  if (sent) {
    return (
      <Container size="sm" py="xl">
        <Card withBorder padding="lg">
          <Stack gap="md">
            <Title order={1} fz="h2">
              <IconCircleCheck size={28} aria-hidden style={{ verticalAlign: 'middle', marginInlineEnd: 8 }} />
              {t('sent.title')}
            </Title>
            <NextSteps supportEmail={supportEmail} />
            <Button component={Link} to="/" variant="light" style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}>
              {t('sent.backToSearch')}
            </Button>
          </Stack>
        </Card>
      </Container>
    );
  }

  return (
    <Container size="lg" py="lg">
      <Grid gap="lg">
        <Grid.Col span={{ base: 12, md: 8 }}>
          <Card withBorder padding="lg" component="form" onSubmit={onSubmit} noValidate>
            <Stack gap="md">
              {account?.role === 'PATIENT' && (
                <Alert color="blue" icon={<IconInfoCircle aria-hidden />}>
                  {t('patientBanner')}
                </Alert>
              )}
              <div>
                <Title order={1} fz="h2">
                  {t('title')}
                </Title>
                <Text c="dimmed">{t('subtitle')}</Text>
              </div>

              <Grid gap="md">
                <Grid.Col span={{ base: 12, md: 6 }}>
                  <TextInput label={t('field.firstName')} required maxLength={60} autoComplete="given-name" {...form.getInputProps('firstName')} />
                </Grid.Col>
                <Grid.Col span={{ base: 12, md: 6 }}>
                  <TextInput label={t('field.familyName')} required maxLength={60} autoComplete="family-name" {...form.getInputProps('familyName')} />
                </Grid.Col>
                <Grid.Col span={{ base: 12, md: 6 }}>
                  <TextInput
                    label={t('field.email')}
                    description={t('help.email')}
                    inputWrapperOrder={['label', 'input', 'description', 'error']}
                    required
                    type="email"
                    inputMode="email"
                    autoComplete="email"
                    dir="ltr"
                    maxLength={254}
                    {...form.getInputProps('email')}
                  />
                </Grid.Col>
                <Grid.Col span={{ base: 12, md: 6 }}>
                  <TextInput
                    label={t('field.phone')}
                    description={t('help.phone')}
                    inputWrapperOrder={['label', 'input', 'description', 'error']}
                    required
                    type="tel"
                    inputMode="tel"
                    autoComplete="tel"
                    dir="ltr"
                    maxLength={20}
                    {...form.getInputProps('phone')}
                  />
                </Grid.Col>
                <Grid.Col span={{ base: 12, md: 6 }}>
                  <Select
                    label={t('field.specialty')}
                    placeholder={t('choose')}
                    required
                    searchable
                    data={(specialties.data ?? []).map((s) => ({ value: s.code, label: s.label }))}
                    disabled={specialties.isLoading}
                    error={form.errors.specialtyCode ?? (specialties.isError ? t('listFailed') : undefined)}
                    value={form.values.specialtyCode || null}
                    onChange={(v) => form.setFieldValue('specialtyCode', v ?? '')}
                    nothingFoundMessage={t('noMatch')}
                  />
                </Grid.Col>
                <Grid.Col span={{ base: 12, md: 6 }}>
                  <TextInput label={t('field.licenceNumber')} required maxLength={40} dir="ltr" {...form.getInputProps('licenceNumber')} />
                </Grid.Col>
                <Grid.Col span={{ base: 12, md: 6 }}>
                  <Select
                    label={t('field.wilaya')}
                    placeholder={t('choose')}
                    required
                    searchable
                    data={(wilayas.data ?? []).map((w) => ({ value: w.code, label: `${w.code} · ${w.label}` }))}
                    disabled={wilayas.isLoading}
                    error={form.errors.wilayaCode ?? (wilayas.isError ? t('listFailed') : undefined)}
                    value={form.values.wilayaCode || null}
                    onChange={(v) => form.setFieldValue('wilayaCode', v ?? '')}
                    nothingFoundMessage={t('noMatch')}
                  />
                </Grid.Col>
                <Grid.Col span={{ base: 12, md: 6 }}>
                  <FileUploadField
                    label={t('field.document')}
                    variant="doc"
                    required
                    value={form.values.document}
                    onChange={(f) => {
                      form.setFieldValue('document', f);
                      form.clearFieldError('document');
                    }}
                    error={form.errors.document as string | undefined}
                    uploading={submit.isPending}
                  />
                </Grid.Col>
                <Grid.Col span={12}>
                  <Textarea
                    label={t('field.message')}
                    placeholder={t('help.messagePlaceholder')}
                    description={<Ltr>{`${form.values.message.length} / ${MESSAGE_MAX}`}</Ltr>}
                    inputWrapperOrder={['label', 'input', 'description', 'error']}
                    autosize
                    minRows={3}
                    maxLength={MESSAGE_MAX}
                    {...form.getInputProps('message')}
                  />
                </Grid.Col>
              </Grid>

              {generalError && <ErrorNotice error={generalError} />}

              <Button type="submit" loading={submit.isPending} style={{ alignSelf: 'flex-end', minHeight: 'var(--touch-target)' }}>
                {t('send')}
              </Button>
              {!account && (
                <Text size="sm" c="dimmed">
                  {t('haveAccount')}{' '}
                  <Anchor component={Link} to="/login">
                    {tc('nav.login')}
                  </Anchor>
                </Text>
              )}
            </Stack>
          </Card>
        </Grid.Col>

        <Grid.Col span={{ base: 12, md: 4 }} visibleFrom="md">
          <Card withBorder padding="lg">
            <Stack gap="sm">
              <Title order={2} fz="h4">
                {t('next.title')}
              </Title>
              <NextSteps supportEmail={supportEmail} />
            </Stack>
          </Card>
        </Grid.Col>
      </Grid>
    </Container>
  );
}
