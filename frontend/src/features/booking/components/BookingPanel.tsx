import { useEffect, useMemo } from 'react';
import { Alert, Anchor, Button, Card, Select, Stack, Tabs, Text, Title } from '@mantine/core';
import { IconInfoCircle } from '@tabler/icons-react';
import { Link, useLocation } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import type { PublicDoctor } from '../api/doctor';
import { publicSlotSource } from '../api/doctor';
import { SlotPicker } from '../../../shared/ui/SlotPicker';
import { Ltr } from '../../../shared/ui/Ltr';
import { PolicyText } from '../../appointments/components/PolicyText';
import { formatPrice } from '../../../shared/lib/format';
import { useIsWide } from '../../../shared/lib/useIsWide';
import { useSession } from '../../../app/session';
import type { Choice } from '../lib/summary';

type Props = {
  doctor: PublicDoctor;
  slug: string;
  choice: Choice;
  onChoice: (c: Choice) => void;
  /** Shown after a 409 or a type change dropped the chosen time. */
  notice?: string | null;
  onContinue: () => void;
};

/** The booking panel of SHR-03: offering tabs, consultation type, CMP-04, policy sentences, Continue. */
export function BookingPanel({ doctor, slug, choice, onChoice, notice, onContinue }: Props) {
  const { t } = useTranslation('booking');
  const wide = useIsWide();
  const { account } = useSession();
  const location = useLocation();

  const bookable = useMemo(() => doctor.offerings.filter((o) => o.bookable), [doctor.offerings]);
  const offering = bookable.find((o) => o.id === choice.offeringId) ?? bookable[0];
  const types = doctor.consultationTypes;
  const typeRequired = types.length > 0;
  const type = typeRequired ? types.find((c) => c.id === choice.typeId) ?? types[0] : undefined;
  const typeId = type?.id ?? null;

  // Settle the address on a definite offering and type.
  useEffect(() => {
    if (!offering) return;
    if (choice.offeringId !== offering.id || (typeRequired && choice.typeId !== typeId)) {
      onChoice({ offeringId: offering.id, typeId, start: choice.offeringId === offering.id ? choice.start : null });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [offering?.id, typeId]);

  const source = useMemo(() => (offering ? publicSlotSource(slug, offering.id, typeId) : null), [slug, offering, typeId]);

  // Registered-only doctor and a visitor who is not logged in: a prompt (state C).
  const registeredOnly = doctor.booking.minimumLevel === 'REGISTERED';
  const returnTo = encodeURIComponent(location.pathname + location.search);
  const isPatient = account?.role === 'PATIENT';

  if (account && !isPatient) {
    return (
      <Alert color="blue" icon={<IconInfoCircle aria-hidden />}>
        {t('panel.forPatients')}
      </Alert>
    );
  }
  if (!offering) {
    return (
      <Text c="dimmed" role="status">
        {t('picker.nothingInHorizon')}
      </Text>
    );
  }

  const price = type ? type.prices.find((p) => p.offeringId === offering.id)?.amount : offering.price;
  const canContinue = !!choice.start && (!typeRequired || !!typeId) && (!registeredOnly || isPatient);

  return (
    <Card withBorder padding="md" aria-label={t('panel.title')}>
      <Stack gap="md">
        <Title order={2} fz="lg">
          {t('panel.title')}
        </Title>

        {bookable.length > 1 && (
          <Tabs
            value={String(offering.id)}
            onChange={(v) => v && onChoice({ offeringId: Number(v), typeId, start: null })}
            aria-label={t('panel.offerings')}
          >
            <Tabs.List grow>
              {bookable.map((o) => (
                <Tabs.Tab key={o.id} value={String(o.id)} style={{ minHeight: 'var(--touch-target)' }}>
                  {t(`offeringType.${o.type}`, { ns: 'common' })}
                </Tabs.Tab>
              ))}
            </Tabs.List>
          </Tabs>
        )}

        {typeRequired && (
          <Select
            label={t('panel.type')}
            allowDeselect={false}
            value={String(typeId)}
            onChange={(v) => v && onChoice({ offeringId: offering.id, typeId: Number(v), start: null })}
            data={types.map((c) => ({ value: String(c.id), label: `${c.name} · ${t('panel.minutes', { count: c.durationMinutes })}` }))}
          />
        )}
        {type?.description && (
          <Text size="sm" c="dimmed">
            {type.description}
          </Text>
        )}

        {notice && (
          <Alert color="yellow" role="status">
            {notice}
          </Alert>
        )}

        {registeredOnly && !isPatient ? (
          <Alert color="blue" icon={<IconInfoCircle aria-hidden />} title={t('panel.registeredOnlyTitle')}>
            <Stack gap="xs">
              <Text size="sm">{t('panel.registeredOnlyBody')}</Text>
              <Button component={Link} to={`/login?returnTo=${returnTo}`} style={{ minHeight: 'var(--touch-target)' }}>
                {t('panel.logIn')}
              </Button>
              <Anchor component={Link} to={`/register?returnTo=${returnTo}`} size="sm">
                {t('panel.register')}
              </Anchor>
            </Stack>
          </Alert>
        ) : (
          <SlotPicker
            source={source}
            visibleDays={wide ? 7 : 4}
            chipsLimit={wide ? 8 : 6}
            columns={3}
            selectedStart={choice.start}
            onSelect={(start) => onChoice({ offeringId: offering.id, typeId, start })}
          />
        )}

        {price != null && (
          <Text>
            {t('panel.fee')}: <Ltr>{formatPrice(price)}</Ltr>
          </Text>
        )}
        <PolicyText windowHours={offering.cancellationWindowHours} modificationPolicy={offering.modificationPolicy} />

        <Button size="md" disabled={!canContinue} onClick={onContinue} style={{ minHeight: 'var(--touch-target)' }}>
          {t('panel.continue')}
        </Button>
      </Stack>
    </Card>
  );
}
