import { Anchor, Badge, Card, Group, Stack, Text, Title } from '@mantine/core';
import { IconMapPin } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import type { PublicDoctor } from '../api/doctor';
import { Ltr } from '../../../shared/ui/Ltr';
import { mapsLink } from '../../../shared/lib/config';

/** The profile part of SHR-03: bio, languages, places. */
export function DoctorProfile({ doctor }: { doctor: PublicDoctor }) {
  const { t } = useTranslation('booking');
  return (
    <Stack gap="md">
      {doctor.bio && (
        <Stack gap={4}>
          <Title order={2} fz="lg">
            {t('profile.about')}
          </Title>
          <Text lang={doctor.bio.language}>{doctor.bio.text}</Text>
        </Stack>
      )}
      {doctor.card.spokenLanguages.length > 0 && (
        <Group gap="xs">
          <Text fw={500}>{t('profile.languages')}:</Text>
          {doctor.card.spokenLanguages.map((l) => (
            <Badge key={l.code} variant="light" color="gray">
              {l.label}
            </Badge>
          ))}
        </Group>
      )}
      {doctor.offerings.filter((o) => o.address).length > 0 && (
        <Stack gap="xs">
          <Title order={2} fz="lg">
            {t('profile.places')}
          </Title>
          {doctor.offerings
            .filter((o) => o.address)
            .map((o) => (
              <Card key={o.id} withBorder padding="sm">
                <Group gap="xs" wrap="nowrap" align="flex-start">
                  <IconMapPin size={18} aria-hidden />
                  <div>
                    <Text size="sm" fw={500}>
                      {t(`offeringType.${o.type}`, { ns: 'common' })}
                    </Text>
                    <Text size="sm">
                      {o.address!.line}, {o.address!.commune.label}, {o.address!.wilaya.label}
                    </Text>
                    <Anchor size="sm" href={mapsLink(o.address!.point.lat, o.address!.point.lng)} target="_blank" rel="noreferrer">
                      {t('profile.openInMaps')}
                    </Anchor>
                  </div>
                </Group>
              </Card>
            ))}
        </Stack>
      )}
      {doctor.card.publicPhone && (
        <Text size="sm">
          {t('profile.phone')}: <Ltr>{doctor.card.publicPhone}</Ltr>
        </Text>
      )}
    </Stack>
  );
}
