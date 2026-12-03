import type { ReactNode } from 'react';
import { Card, Group, Skeleton, Stack, Text, UnstyledButton } from '@mantine/core';
import { IconChevronRight } from '@tabler/icons-react';
import { Link } from 'react-router-dom';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { Ltr } from '../../../shared/ui/Ltr';

type Props = {
  label: string;
  /** null while loading. */
  value: number | null;
  /** A short line under the number: a breakdown or the period. */
  detail?: ReactNode;
  /** Where the tile opens, with the list filtered (W-74). */
  to?: string;
  /** Draws the eye to a count that needs action (pending applications, failed deliveries). */
  attention?: boolean;
  icon?: ReactNode;
};

/**
 * CMP-A1: one dashboard counter. The number is the tile's name for screen readers ("12 pending applications"),
 * Latin digits in every language. A tile with `to` is one link; the arrow marks it, never colour alone.
 */
export function CounterTile({ label, value, detail, to, attention, icon }: Props) {
  const body = (
    <Stack gap={4}>
      <Group justify="space-between" wrap="nowrap" gap="xs">
        <Text size="sm" c="dimmed" fw={500}>
          {label}
        </Text>
        {icon}
      </Group>
      {value === null ? (
        <Skeleton height={36} width={80} />
      ) : (
        <Text fz={32} fw={700} lh={1.1} c={attention && value > 0 ? 'orange.8' : undefined}>
          <Ltr>{value}</Ltr>
        </Text>
      )}
      {(detail || to) && (
        <Group justify="space-between" wrap="nowrap" gap="xs">
          <Text size="xs" c="dimmed">
            {detail}
          </Text>
          {to && (
            <DirIcon>
              <IconChevronRight size={16} aria-hidden />
            </DirIcon>
          )}
        </Group>
      )}
    </Stack>
  );

  const card = (
    <Card withBorder padding="md" h="100%" style={attention && value ? { borderInlineStart: '4px solid var(--mantine-color-orange-6)' } : undefined}>
      {body}
    </Card>
  );

  return to ? (
    <UnstyledButton component={Link} to={to} aria-label={value === null ? label : `${value} ${label}`} style={{ display: 'block', height: '100%' }}>
      {card}
    </UnstyledButton>
  ) : (
    card
  );
}
