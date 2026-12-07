import { useEffect, useState } from 'react';
import {
  Alert,
  Anchor,
  Avatar,
  Box,
  Button,
  Card,
  Checkbox,
  Chip,
  Container,
  Grid,
  Group,
  Input,
  Select,
  Skeleton,
  Stack,
  Text,
  TextInput,
  Textarea,
  Title,
} from '@mantine/core';
import { IconChevronRight, IconLock } from '@tabler/icons-react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { usePracticeProfile, useRemovePhoto, useUpdateProfile, useUploadPhoto, type PracticeProfile } from '../api/profile';
import { useSpokenLanguages, useSupportContact } from '../../search/api/reference';
import { ApiError } from '../../../shared/api/errors';
import { DoctorCard, type DoctorCardData } from '../../../shared/ui/DoctorCard';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { FileUploadField } from '../../../shared/ui/FileUploadField';
import { Ltr, Name } from '../../../shared/ui/Ltr';
import { useSavedToast } from '../../../shared/ui/SavedToast';
import { FEATURES } from '../../../shared/lib/features';
import { useIsWide } from '../../../shared/lib/useIsWide';

const BIO_MAX = 1000;
type BioLanguage = 'en' | 'ar' | 'fr';
const BIO_LANGUAGES: { value: BioLanguage; label: string }[] = [
  { value: 'ar', label: 'العربية' },
  { value: 'fr', label: 'Français' },
  { value: 'en', label: 'English' },
];

type Values = { bio: string; bioLanguage: BioLanguage; languages: string[]; publicPhone: string; coverageAgreement: boolean };

const valuesOf = (p: PracticeProfile): Values => ({
  bio: p.bio?.text ?? '',
  bioLanguage: (p.bio?.language as BioLanguage | undefined) ?? 'fr',
  languages: p.spokenLanguageCodes,
  publicPhone: p.publicPhone ?? '',
  coverageAgreement: p.coverageAgreement,
});

/**
 * The preview comes from the server (EP-060 `preview`, correction CN-5); the page overlays only what the form edits.
 * Until the doctor has an active offering it is null, and the card shows without the location line.
 */
function previewCard(p: PracticeProfile, v: Values, languageLabel: (code: string) => string): DoctorCardData {
  const base: DoctorCardData = p.preview ?? {
    slug: p.slug,
    firstName: p.locked.firstName,
    familyName: p.locked.familyName,
    specialtyLabel: p.locked.specialty.label,
    photoUrl: p.photoUrl,
    verified: true,
    locationLine: { kind: 'COMMUNE', label: null },
    spokenLanguages: [],
    coverageAgreement: false,
    videoAvailable: false,
    phoneOnly: p.bookingMode === 'PHONE_ONLY',
    publicPhone: null,
  };
  return {
    ...base,
    photoUrl: p.photoUrl,
    spokenLanguages: v.languages.map((code) => ({ code, label: languageLabel(code) })),
    coverageAgreement: v.coverageAgreement,
    publicPhone: v.publicPhone.trim() || null,
  };
}

function ProfileForm({ profile }: { profile: PracticeProfile }) {
  const { t } = useTranslation('doctorProfile');
  const { t: tc } = useTranslation();
  const { t: tu } = useTranslation('practiceUi');
  const wide = useIsWide();
  const languages = useSpokenLanguages();
  const support = useSupportContact();
  const update = useUpdateProfile();
  const upload = useUploadPhoto();
  const remove = useRemovePhoto();
  const toast = useSavedToast();
  const [v, setV] = useState<Values>(() => valuesOf(profile));
  const [phoneError, setPhoneError] = useState<string | null>(null);
  const phoneOnly = profile.bookingMode === 'PHONE_ONLY';
  const supportEmail = support.data?.supportEmail ?? 'support@sehatii.dz';

  // CMP-11: the contact number's errors sit under it.
  useEffect(() => {
    const e = update.error;
    if (!(e instanceof ApiError)) return;
    const fe = e.fieldErrors.find((f) => f.field === 'publicPhone');
    if (fe) setPhoneError(tc(`fieldErrors.${fe.code}`, { defaultValue: tc('fieldErrors.unknown') }));
  }, [update.error, tc]);

  const photoError =
    upload.error instanceof ApiError
      ? (() => {
          const fe = upload.error.fieldErrors.find((f) => f.field === 'photo');
          if (fe?.code === 'FILE_TOO_LARGE') return tu('file.tooLargeImage');
          if (fe?.code === 'FILE_TYPE_NOT_ALLOWED') return tu('file.typeImage');
          return null;
        })()
      : null;

  const save = () => {
    if (phoneOnly && !v.publicPhone.trim()) {
      setPhoneError(tc('fieldErrors.PUBLIC_PHONE_REQUIRED'));
      setTimeout(() => document.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus(), 0);
      return;
    }
    setPhoneError(null);
    update.mutate(
      {
        bio: v.bio.trim() ? { text: v.bio.trim(), language: v.bioLanguage } : null,
        spokenLanguageCodes: v.languages,
        publicPhone: v.publicPhone.trim() || null,
        // Deferred (V1-D): the server takes only the default until the label ships.
        coverageAgreement: FEATURES.coverageAgreement ? v.coverageAgreement : false,
      },
      { onSuccess: (p) => { setV(valuesOf(p)); toast.show(tu('saved')); } },
    );
  };

  const languageLabel = (code: string) => languages.data?.find((l) => l.code === code)?.label ?? code;
  const placed = update.error instanceof ApiError && update.error.fieldErrors.some((f) => f.field === 'publicPhone');

  const locked = (
    <Alert color="gray" icon={<IconLock aria-hidden />} title={t('profile.lockedTitle')}>
      <Stack gap={4}>
        <Text size="sm">
          <Name>{profile.locked.firstName}</Name> <Name>{profile.locked.familyName}</Name> · {profile.locked.specialty.label} · {t('profile.licence')}{' '}
          <Ltr>{profile.locked.licenceNumber}</Ltr>
        </Text>
        <Text size="sm">
          {t('profile.lockedHelp')}{' '}
          <Anchor href={`mailto:${supportEmail}`}>
            <Ltr>{supportEmail}</Ltr>
          </Anchor>
        </Text>
      </Stack>
    </Alert>
  );

  const photo = (
    <Group align="flex-start" gap="md" wrap="nowrap">
      <Avatar src={profile.photoUrl ?? undefined} size={72} radius="md" alt="">
        {profile.locked.firstName.charAt(0)}
      </Avatar>
      <Box style={{ flex: 1, minWidth: 0 }}>
        <FileUploadField
          label={t('profile.photo')}
          variant="image"
          value={null}
          currentName={profile.photoUrl ? t('profile.currentPhoto') : null}
          onChange={(file) => {
            if (file) upload.mutate(file);
            else remove.mutate();
          }}
          error={photoError}
          uploading={upload.isPending || remove.isPending}
        />
        {(upload.error && !photoError) || remove.error ? <ErrorNotice error={upload.error ?? remove.error} /> : null}
      </Box>
    </Group>
  );

  const form = (
    <Stack gap="md">
      {locked}
      {FEATURES.profilePhoto && photo}
      <Textarea
        label={t('profile.bio')}
        description={<Ltr>{`${v.bio.length} / ${BIO_MAX}`}</Ltr>}
        inputWrapperOrder={['label', 'input', 'description', 'error']}
        autosize
        minRows={4}
        maxLength={BIO_MAX}
        // An Arabic bio is right-to-left even in an English interface, and the reverse.
        dir={v.bioLanguage === 'ar' ? 'rtl' : 'ltr'}
        lang={v.bioLanguage}
        value={v.bio}
        onChange={(e) => setV({ ...v, bio: e.currentTarget.value })}
      />
      <Select
        label={t('profile.bioLanguage')}
        data={BIO_LANGUAGES}
        value={v.bioLanguage}
        onChange={(x) => setV({ ...v, bioLanguage: (x as BioLanguage) ?? v.bioLanguage })}
        allowDeselect={false}
        w={220}
      />
      <Input.Wrapper label={t('profile.languages')}>
        {languages.isLoading ? (
          <Skeleton height={32} mt={4} />
        ) : languages.isError ? (
          <Text size="sm" c="red">
            {t('listFailed')}
          </Text>
        ) : (
          <Chip.Group multiple value={v.languages} onChange={(x) => setV({ ...v, languages: x.slice(0, 10) })}>
            <Group gap="xs" mt={4}>
              {(languages.data ?? []).map((l) => (
                <Chip key={l.code} value={l.code}>
                  {l.label}
                </Chip>
              ))}
            </Group>
          </Chip.Group>
        )}
      </Input.Wrapper>
      <TextInput
        label={phoneOnly ? t('profile.publicPhoneRequired') : t('profile.publicPhone')}
        description={t('profile.publicPhoneHelp')}
        inputWrapperOrder={['label', 'input', 'description', 'error']}
        required={phoneOnly}
        type="tel"
        inputMode="tel"
        dir="ltr"
        maxLength={20}
        value={v.publicPhone}
        onChange={(e) => {
          setV({ ...v, publicPhone: e.currentTarget.value });
          setPhoneError(null);
        }}
        error={phoneError}
      />
      {FEATURES.coverageAgreement && (
        <Input.Wrapper label={t('profile.agreement')} description={t('profile.agreementHelp')} inputWrapperOrder={['label', 'input', 'description']}>
          <Group gap="sm" mt={4}>
            <Checkbox
              label={t('profile.agreementLabel')}
              checked={v.coverageAgreement}
              onChange={(e) => setV({ ...v, coverageAgreement: e.currentTarget.checked })}
            />
            {!v.coverageAgreement && (
              <Text size="sm" c="dimmed">
                {t('profile.notDeclared')}
              </Text>
            )}
          </Group>
        </Input.Wrapper>
      )}
      {update.error && !placed ? <ErrorNotice error={update.error} /> : null}
      <Button onClick={save} loading={update.isPending} style={{ alignSelf: 'flex-end', minHeight: 'var(--touch-target)' }}>
        {t('profile.save')}
      </Button>
    </Stack>
  );

  const preview = (
    <Card withBorder padding="lg" style={wide ? { position: 'sticky', insetBlockStart: 'calc(var(--mantine-spacing-xl) * 3)' } : undefined}>
      <Stack gap="sm">
        <Title order={2} fz="h5">
          {t('profile.preview')}
        </Title>
        <DoctorCard doctor={previewCard(profile, v, languageLabel)} variant="list" />
        <Text size="xs" c="dimmed">
          {t('profile.previewHelp')}
        </Text>
        {FEATURES.policiesPage && (
          <Anchor component={Link} to="/doctor/policies" size="sm">
            {t('profile.changeExposure')}{' '}
            <DirIcon>
              <IconChevronRight size={14} aria-hidden />
            </DirIcon>
          </Anchor>
        )}
      </Stack>
    </Card>
  );

  return (
    <>
      <Grid gap="lg">
        <Grid.Col span={{ base: 12, md: 8 }}>
          <Card withBorder padding="lg">{form}</Card>
        </Grid.Col>
        <Grid.Col span={{ base: 12, md: 4 }}>{preview}</Grid.Col>
      </Grid>
      {toast.node}
    </>
  );
}

/** DOC-09: profile editing, /doctor/profile. Changes publish at once (v1). */
export default function ProfileEditPage() {
  const { t } = useTranslation('doctorProfile');
  const q = usePracticeProfile();
  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        <div>
          <Title order={1} fz="h2">
            {t('profile.title')}
          </Title>
          <Text c="dimmed">{t('profile.subtitle')}</Text>
        </div>
        {q.isLoading ? (
          <Stack gap="md" aria-busy="true" aria-label={t('loading')}>
            <Skeleton height={80} />
            <Skeleton height={200} />
            <Skeleton height={120} />
          </Stack>
        ) : q.error || !q.data ? (
          <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />
        ) : (
          <ProfileForm profile={q.data} />
        )}
      </Stack>
    </Container>
  );
}
