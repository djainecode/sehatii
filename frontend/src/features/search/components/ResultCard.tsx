import { useMemo, useState } from 'react';
import { Anchor, Button, Card, Group, SimpleGrid, Stack, Tabs, Text } from '@mantine/core';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { DoctorCard } from '../../../shared/ui/DoctorCard';
import { Ltr } from '../../../shared/ui/Ltr';
import { formatDayShort, formatPrice, formatTime } from '../../../shared/lib/format';
import { useIsWide } from '../../../shared/lib/useIsWide';
import type { SearchResult } from '../api/useSearchDoctors';
import classes from './ResultCard.module.css';

type Props = {
  result: SearchResult;
  highlighted: boolean;
  onHighlight: (slug: string) => void;
};

const IN_PERSON = ['CABINET', 'CLINIC'] as const;

/** W-6: one offering per card. Two in-person offerings get a two-tab strip, defaulting to the earliest time. */
export function ResultCard({ result, highlighted, onHighlight }: Props) {
  const { t, i18n } = useTranslation('search');
  const wide = useIsWide();
  const { doctor, offerings, chips, price } = result;

  const inPerson = offerings.filter((o) => (IN_PERSON as readonly string[]).includes(o.type));
  const earliest = useMemo(() => {
    const withTime = [...inPerson].filter((o) => o.nextAvailableAt).sort((a, b) => a.nextAvailableAt!.localeCompare(b.nextAvailableAt!));
    return (withTime[0] ?? inPerson[0])?.id;
  }, [inPerson]);
  const [tab, setTab] = useState<string | null>(null);
  const activeId = inPerson.length > 1 ? Number(tab ?? earliest) : (inPerson[0]?.id ?? offerings[0]?.id);
  const active = offerings.find((o) => o.id === activeId);

  const base = `/doctors/${doctor.slug}`;
  const typeParam = chips?.consultationType ? `&type=${chips.consultationType.id}` : '';
  const chipsMatch = chips && chips.offeringId === activeId && chips.firstDay;
  const maxChips = wide ? 6 : 3;
  const startsAt = chipsMatch ? chips.firstDay!.startsAt.slice(0, maxChips) : [];

  return (
    <Card withBorder padding="md" data-highlighted={highlighted || undefined} className={classes.card} onClick={() => onHighlight(doctor.slug)}>
      <Stack gap="sm">
        <DoctorCard doctor={doctor} variant={doctor.phoneOnly ? 'contact' : 'list'} to={base} />

        {price && (
          <Text size="sm">
            {t('card.from')} <Ltr>{formatPrice(price.amount)}</Ltr>
            {price.forType ? ` · ${price.forType}` : ''}
          </Text>
        )}

        {inPerson.length > 1 && (
          <Tabs value={String(activeId)} onChange={setTab} aria-label={t('card.offeringTabs')}>
            <Tabs.List grow>
              {inPerson.map((o) => (
                <Tabs.Tab key={o.id} value={String(o.id)} style={{ minHeight: 'var(--touch-target)' }}>
                  {o.locationLine.label ?? t(`offeringType.${o.type}`, { ns: 'shared' })}
                </Tabs.Tab>
              ))}
            </Tabs.List>
          </Tabs>
        )}

        {!doctor.phoneOnly && (
          <Stack gap="xs">
            {startsAt.length > 0 ? (
              <>
                <Text size="sm" fw={500}>
                  <Ltr>{formatDayShort(i18n.language, chips!.firstDay!.date)}</Ltr>
                </Text>
                <SimpleGrid cols={3} spacing="xs">
                  {startsAt.map((s) => (
                    <Button
                      key={s}
                      component={Link}
                      to={`${base}?offering=${activeId}${typeParam}&start=${encodeURIComponent(s)}`}
                      variant="default"
                      className={classes.chip}
                    >
                      <Ltr>{formatTime(s)}</Ltr>
                    </Button>
                  ))}
                </SimpleGrid>
              </>
            ) : active?.nextAvailableAt ? (
              <Text size="sm">
                {t('card.next')}: <Ltr>{formatDayShort(i18n.language, active.nextAvailableAt.slice(0, 10))}</Ltr>
              </Text>
            ) : (
              <Text size="sm" c="dimmed">
                {t('card.noFreeTime')}
              </Text>
            )}
            <Group justify="space-between">
              <Anchor component={Link} to={`${base}?offering=${activeId ?? ''}${typeParam}`} size="sm">
                {t('card.seeAllTimes')}
              </Anchor>
              <Anchor component={Link} to={base} size="sm">
                {t('card.viewProfile')}
              </Anchor>
            </Group>
          </Stack>
        )}
      </Stack>
    </Card>
  );
}
