import { useEffect, useState } from 'react';
import { Badge, Button, Card, Container, Group, SimpleGrid, Skeleton, Stack, Text, Title, UnstyledButton } from '@mantine/core';
import { IconPlus } from '@tabler/icons-react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useDeactivateOffering, useOfferings, useReactivateOffering, type Offering } from '../api/offerings';
import { ApiError } from '../../../shared/api/errors';
import { BlockedNotice } from '../../../shared/ui/BlockedNotice';
import { ConfirmSheet } from '../../../shared/ui/ConfirmSheet';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { OFFERING_TYPES, OfferingBadge, type OfferingType } from '../../../shared/ui/OfferingBadge';
import { useSavedToast } from '../../../shared/ui/SavedToast';
import { Ltr } from '../../../shared/ui/Ltr';

const IN_PERSON: OfferingType[] = ['CABINET', 'CLINIC'];

function StatusChip({ offering, phoneOnly }: { offering: Offering; phoneOnly: boolean }) {
  const { t } = useTranslation('doctorProfile');
  if (!offering.active) return <Badge color="gray" variant="outline" styles={{ root: { borderStyle: 'dashed' } }}>{t('offerings.inactive')}</Badge>;
  if (offering.live) return <Badge color="teal" variant="light">{t('offerings.live')}</Badge>;
  const reason = phoneOnly && IN_PERSON.includes(offering.type) ? t('offerings.notLivePhone') : t('offerings.notLiveWindow');
  return (
    <Badge color="orange" variant="light">
      {t('offerings.notLive')}: {reason}
    </Badge>
  );
}

/** "12 Rue …, Bab Ezzouar", "Online · you send the meeting link", or the coverage area. */
function LocationLine({ offering }: { offering: Offering }) {
  const { t } = useTranslation('doctorProfile');
  if (offering.type === 'VIDEO') return <Text size="sm">{t('offerings.videoLine')}</Text>;
  const parts = [offering.location?.addressLine, offering.locationSummary.label].filter(Boolean);
  return <Text size="sm">{parts.join(', ') || t('offerings.noLocation')}</Text>;
}

type Refusal = { offeringId: number; error: ApiError };

/** DOC-05: offerings list, /doctor/offerings. One card per offering, add tiles for the types not created yet. */
export default function OfferingsListPage() {
  const { t } = useTranslation('doctorProfile');
  const { t: tu } = useTranslation('practiceUi');
  const navigate = useNavigate();
  const location = useLocation();
  const q = useOfferings();
  const deactivate = useDeactivateOffering();
  const reactivate = useReactivateOffering();
  const toast = useSavedToast();
  const showToast = toast.show;
  const [confirm, setConfirm] = useState<Offering | null>(null);
  const [refusal, setRefusal] = useState<Refusal | null>(null);

  // DOC-06 comes back here after a save (W-43): show "Saved" once.
  useEffect(() => {
    if ((location.state as { saved?: boolean } | null)?.saved) {
      showToast(tu('saved'));
      navigate(location.pathname, { replace: true, state: null });
    }
  }, [location.state, location.pathname, navigate, showToast, tu]);

  const header = (
    <div>
      <Title order={1} fz="h2">
        {t('offerings.title')}
      </Title>
      <Text c="dimmed">{t('offerings.subtitle')}</Text>
    </div>
  );

  if (q.isLoading) {
    return (
      <Container size="lg" py="lg">
        <Stack gap="md" aria-busy="true" aria-label={t('loading')}>
          {header}
          <SimpleGrid cols={{ base: 1, md: 2 }}>
            {[0, 1, 2].map((i) => (
              <Skeleton key={i} height={150} radius="md" />
            ))}
          </SimpleGrid>
        </Stack>
      </Container>
    );
  }
  if (q.error || !q.data) {
    return (
      <Container size="lg" py="lg">
        <Stack gap="md">
          {header}
          <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />
        </Stack>
      </Container>
    );
  }

  const { items, bookingMode } = q.data;
  const phoneOnly = bookingMode === 'PHONE_ONLY';
  const missing = OFFERING_TYPES.filter((type) => !items.some((o) => o.type === type));
  const liveCount = items.filter((o) => o.live).length;

  const onDeactivate = (o: Offering) =>
    deactivate.mutate(o.id, {
      onSuccess: () => {
        setConfirm(null);
        setRefusal(null);
      },
      onError: (e) => {
        if (e instanceof ApiError && e.code === 'OFFERING_HAS_FUTURE_APPOINTMENTS') {
          setConfirm(null);
          setRefusal({ offeringId: o.id, error: e });
        }
      },
    });

  const onReactivate = (o: Offering) =>
    reactivate.mutate(o.id, {
      onSuccess: () => setRefusal(null),
      onError: (e) => {
        if (e instanceof ApiError) setRefusal({ offeringId: o.id, error: e });
      },
    });

  const refusalNotice = (o: Offering) => {
    if (refusal?.offeringId !== o.id) return null;
    const e = refusal.error;
    if (e.code === 'OFFERING_HAS_FUTURE_APPOINTMENTS') {
      return (
        <BlockedNotice
          message={t('offerings.blocked', { type: tu(`offering.${o.type}`), count: Number(e.params.count ?? 0) })}
          action={t('offerings.blockedAction')}
          agendaDate={(e.params.firstDate as string | undefined) ?? null}
        />
      );
    }
    return <ErrorNotice error={e} />;
  };

  const tiles = missing.map((type) => (
    <UnstyledButton
      key={type}
      component={Link}
      to={`/doctor/offerings/new?type=${type}`}
      p="md"
      style={{ border: '1px dashed var(--mantine-color-default-border)', borderRadius: 'var(--mantine-radius-md)', minHeight: 'var(--touch-target)' }}
    >
      <Group gap="sm">
        <IconPlus size={18} aria-hidden />
        <Text fw={500}>{t(`offerings.add.${type}`)}</Text>
        <OfferingBadge type={type} />
      </Group>
    </UnstyledButton>
  ));

  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        {header}

        {items.length === 0 ? (
          <Card withBorder padding="lg">
            <Stack gap="md">
              <Title order={2} fz="h4">
                {t('offerings.emptyTitle')}
              </Title>
              <Text>{t('offerings.emptyBody')}</Text>
              <Text size="sm" c="dimmed">
                {t('offerings.tapType')}
              </Text>
              <SimpleGrid cols={{ base: 1, sm: 2 }}>{tiles}</SimpleGrid>
            </Stack>
          </Card>
        ) : (
          <SimpleGrid cols={{ base: 1, md: 2 }}>
            {items.map((o) => (
              <Stack key={o.id} gap="xs">
                {refusalNotice(o)}
                <Card
                  withBorder
                  padding="md"
                  style={o.active ? undefined : { borderStyle: 'dashed' }}
                >
                  <Stack gap="xs">
                    <Group justify="space-between" wrap="wrap" gap="xs">
                      <OfferingBadge type={o.type} state={o.active ? 'active' : 'off'} />
                      <StatusChip offering={o} phoneOnly={phoneOnly} />
                    </Group>
                    <LocationLine offering={o} />
                    {o.active ? (
                      phoneOnly && IN_PERSON.includes(o.type) ? (
                        <Text size="sm" c="dimmed">
                          {t('offerings.phoneOnlyCard')}
                        </Text>
                      ) : (
                        <Text size="sm" c="dimmed">
                          {o.windowCount === 0 ? t('offerings.noWindow') : t('offerings.windows', { count: o.windowCount })} ·{' '}
                          {t('offerings.slotLength')} <Ltr>{`${o.slotLength.effective} min`}</Ltr>
                          {o.slotLength.source !== 'OFFERING' && ` ${t('offerings.default')}`}
                        </Text>
                      )
                    ) : (
                      <Text size="sm" c="dimmed">
                        {t('offerings.windowsOff')}
                      </Text>
                    )}
                    {o.active && !o.live && o.notLiveReason === 'NO_WINDOW' && !(phoneOnly && IN_PERSON.includes(o.type)) && (
                      <Text size="sm">{t('offerings.addWindowToGoLive')}</Text>
                    )}
                    <Group gap="xs" mt="xs" wrap="wrap">
                      {o.active ? (
                        <>
                          <Button component={Link} to={`/doctor/offerings/${o.id}`} variant="default" size="sm" style={{ minHeight: 'var(--touch-target)' }}>
                            {t('offerings.edit')}
                          </Button>
                          <Button component={Link} to={`/doctor/schedule?offering=${o.id}`} variant="default" size="sm" style={{ minHeight: 'var(--touch-target)' }}>
                            {t('offerings.windowsAction')}
                          </Button>
                          <Button variant="subtle" color="red" size="sm" onClick={() => setConfirm(o)} style={{ minHeight: 'var(--touch-target)' }}>
                            {t('offerings.deactivate')}
                          </Button>
                        </>
                      ) : (
                        <Button
                          variant="light"
                          size="sm"
                          loading={reactivate.isPending && reactivate.variables === o.id}
                          onClick={() => onReactivate(o)}
                          style={{ minHeight: 'var(--touch-target)' }}
                        >
                          {t('offerings.reactivate')}
                        </Button>
                      )}
                    </Group>
                  </Stack>
                </Card>
              </Stack>
            ))}
            {tiles}
          </SimpleGrid>
        )}
      </Stack>

      <ConfirmSheet
        opened={!!confirm}
        onClose={() => setConfirm(null)}
        title={confirm ? t('offerings.deactivateTitle', { type: tu(`offering.${confirm.type}`) }) : ''}
        context={t('offerings.deactivateBody')}
        lateNotice={confirm && confirm.live && liveCount === 1 ? t('offerings.lastLive') : undefined}
        keepLabel={t('offerings.keep')}
        confirmLabel={t('offerings.deactivate')}
        pending={deactivate.isPending}
        error={deactivate.error instanceof ApiError && deactivate.error.code === 'OFFERING_HAS_FUTURE_APPOINTMENTS' ? null : deactivate.error}
        onConfirm={() => confirm && onDeactivate(confirm)}
      />
      {toast.node}
    </Container>
  );
}
