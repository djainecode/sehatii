import { Anchor, Avatar, Card, Group, Stack, Text } from '@mantine/core';
import { IconCalendar, IconCoin, IconMapPin, IconStethoscope } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { Ltr, Name } from '../../../shared/ui/Ltr';
import { formatDate, formatPrice, formatTime } from '../../../shared/lib/format';
import { mapsLink } from '../../../shared/lib/config';
import type { components } from '../../../shared/api/schema';

type Address = components['schemas']['PublicAddress'];

/** W-26: the appointment summary used by PAT-01, GST-01, SHR-04, PAT-03, GST-02 and SHR-10. */
export type SummaryData = {
  doctor: { firstName: string; familyName: string; specialtyLabel: string; photoUrl?: string | null };
  offering: { type: components['schemas']['OfferingType']; address: Address | null };
  startAt: string;
  endAt: string;
  consultationType: { name: string; durationMinutes: number; price: number | null } | null;
  patientAddress?: string | null;
};

export function AppointmentSummary({ data, withMapLink = false }: { data: SummaryData; withMapLink?: boolean }) {
  const { t } = useTranslation('shared');
  const { doctor, offering, consultationType } = data;
  return (
    <Card withBorder padding="md" aria-label={t('appointments:summary.title')}>
      <Stack gap="sm">
        <Group wrap="nowrap" gap="md">
          <Avatar src={doctor.photoUrl ?? undefined} size={48} radius="md" alt="">
            {doctor.firstName.charAt(0)}
          </Avatar>
          <div>
            <Text fw={600}>
              <Name>{doctor.firstName}</Name> <Name>{doctor.familyName}</Name>
            </Text>
            <Text size="sm" c="dimmed">
              {doctor.specialtyLabel}
            </Text>
          </div>
        </Group>

        <Group gap="xs" wrap="nowrap" align="flex-start">
          <IconCalendar size={18} aria-hidden />
          <Text>
            <Ltr>{formatDate(data.startAt)}</Ltr> · <Ltr>{formatTime(data.startAt)}</Ltr>–<Ltr>{formatTime(data.endAt)}</Ltr>
          </Text>
        </Group>

        <Group gap="xs" wrap="nowrap" align="flex-start">
          <IconMapPin size={18} aria-hidden />
          <div>
            <Text>{t(`offeringType.${offering.type}`)}</Text>
            {offering.address && (
              <Text size="sm" c="dimmed">
                {offering.address.line}, {offering.address.commune.label}, {offering.address.wilaya.label}
              </Text>
            )}
            {withMapLink && offering.address && (
              <Anchor size="sm" href={mapsLink(offering.address.point.lat, offering.address.point.lng)} target="_blank" rel="noreferrer">
                {t('appointments:summary.openInMaps')}
              </Anchor>
            )}
            {data.patientAddress && (
              <Text size="sm" c="dimmed">
                {t('appointments:summary.visitAddress')}: {data.patientAddress}
              </Text>
            )}
          </div>
        </Group>

        {consultationType && (
          <Group gap="xs" wrap="nowrap" align="flex-start">
            <IconStethoscope size={18} aria-hidden />
            <Text>
              {consultationType.name} · <Ltr>{t('appointments:summary.minutes', { count: consultationType.durationMinutes })}</Ltr>
            </Text>
          </Group>
        )}

        {consultationType?.price != null && (
          <Group gap="xs" wrap="nowrap">
            <IconCoin size={18} aria-hidden />
            <Text>
              <Ltr>{formatPrice(consultationType.price)}</Ltr>
            </Text>
          </Group>
        )}
      </Stack>
    </Card>
  );
}
