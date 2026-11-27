import { Anchor, Avatar, Badge, Button, Group, Stack, Text } from '@mantine/core';
import { IconPhone, IconRosetteDiscountCheck, IconVideo } from '@tabler/icons-react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import type { components } from '../api/schema';
import { Name, Ltr } from './Ltr';

export type DoctorCardData = components['schemas']['DoctorCard'];
type Variant = 'list' | 'header' | 'admin' | 'contact';

type Props = { doctor: DoctorCardData; variant?: Variant; to?: string };

/** The location line, built from the structured label so the client translates "Video consultation". */
export function locationLineText(
  t: (k: string) => string,
  line: { kind: 'COMMUNE' | 'VIDEO' | 'HOME_AREA'; label: string | null },
): string {
  if (line.kind === 'VIDEO') return t('location.video');
  return line.label ?? '';
}

/** CMP-05: doctor card. The contact variant (phone-only doctor) has a tel: link and no slots. */
export function DoctorCard({ doctor, variant = 'list', to }: Props) {
  const { t } = useTranslation('shared');
  const fullName = (
    <>
      <Name>{doctor.firstName}</Name> <Name>{doctor.familyName}</Name>
    </>
  );
  const phoneOnly = variant === 'contact' || doctor.phoneOnly;
  return (
    <Group wrap="nowrap" align="flex-start" gap="md">
      <Avatar src={doctor.photoUrl ?? undefined} size={64} radius="md" alt="">
        {doctor.firstName.charAt(0)}
      </Avatar>
      <Stack gap={4} style={{ minWidth: 0, flex: 1 }}>
        {to ? (
          <Anchor component={Link} to={to} fw={600} fz="lg" lh={1.2} c="inherit" underline="hover">
            {fullName}
          </Anchor>
        ) : (
          <Text fw={600} fz="lg" lh={1.2}>
            {fullName}
          </Text>
        )}
        <Text size="sm">{doctor.specialtyLabel}</Text>
        <Text size="sm" c="dimmed">
          {locationLineText(t, doctor.locationLine)}
        </Text>
        <Group gap={6}>
          {doctor.verified && (
            <Badge color="teal" variant="light" leftSection={<IconRosetteDiscountCheck size={14} aria-hidden />}>
              {t('search:card.verified')}
            </Badge>
          )}
          {doctor.videoAvailable && variant !== 'header' && (
            <Badge color="blue" variant="light" leftSection={<IconVideo size={14} aria-hidden />}>
              {t('search:card.videoAvailable')}
            </Badge>
          )}
          {doctor.coverageAgreement && (
            <Badge color="gray" variant="light">
              {t('search:card.coverageAgreement')}
            </Badge>
          )}
        </Group>
        {phoneOnly && doctor.publicPhone && (
          <Stack gap={4} mt={4}>
            <Button
              component="a"
              href={`tel:${doctor.publicPhone}`}
              variant="light"
              leftSection={<IconPhone size={16} aria-hidden />}
              style={{ minHeight: 'var(--touch-target)', alignSelf: 'flex-start' }}
            >
              {t('search:card.call')} <Ltr>{doctor.publicPhone}</Ltr>
            </Button>
            <Text size="sm" c="dimmed">
              {t('search:card.onlineNotAvailable')}
            </Text>
          </Stack>
        )}
      </Stack>
    </Group>
  );
}
