import { Group, Stack, Table, Text, UnstyledButton } from '@mantine/core';
import { IconChevronRight } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import type { AccountListItem } from '../api/accounts';
import { AccountStatusBadges, RoleBadge } from './AccountBadges';
import { DirIcon } from '../../../shared/ui/DirIcon';
import { Ltr, Name } from '../../../shared/ui/Ltr';

type Props = { account: AccountListItem; onOpen: (a: AccountListItem) => void; selected?: boolean };

/** An admin's display name is the email: shown left to right like any address. */
const DisplayName = ({ a }: { a: AccountListItem }) => (a.role === 'ADMIN' ? <Ltr>{a.displayName}</Ltr> : <Name>{a.displayName}</Name>);

/**
 * CMP-A2: one account in ADM-04's list, with its status. Phone: a card that opens the drawer.
 * The whole card is one button; email and phone stay left to right in Arabic.
 */
export function UserCard({ account: a, onOpen, selected }: Props) {
  const { t } = useTranslation('admin');
  return (
    <UnstyledButton
      onClick={() => onOpen(a)}
      aria-label={t('users.open', { name: a.displayName })}
      aria-pressed={selected}
      style={{ display: 'block', width: '100%' }}
    >
      <Group justify="space-between" align="flex-start" wrap="nowrap" p="sm">
        <Stack gap={2} style={{ minWidth: 0 }}>
          <Text fw={600} truncate>
            <DisplayName a={a} />
          </Text>
          <Text size="sm" c="dimmed" truncate>
            <Ltr>{a.email}</Ltr>
          </Text>
          {a.phone && (
            <Text size="sm" c="dimmed">
              <Ltr>{a.phone}</Ltr>
            </Text>
          )}
          <Group gap={6} mt={4}>
            <RoleBadge role={a.role} />
            <AccountStatusBadges status={a.status} setupPending={a.setupPending} />
          </Group>
        </Stack>
        <DirIcon>
          <IconChevronRight size={18} aria-hidden />
        </DirIcon>
      </Group>
    </UnstyledButton>
  );
}

/** CMP-A2 wide: a table row; Enter or a click opens the drawer. */
export function UserTableRow({ account: a, onOpen, selected }: Props) {
  const { t } = useTranslation('admin');
  return (
    <Table.Tr
      onClick={() => onOpen(a)}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onOpen(a);
        }
      }}
      tabIndex={0}
      aria-label={t('users.open', { name: a.displayName })}
      aria-selected={selected}
      style={{ cursor: 'pointer' }}
      bg={selected ? 'var(--mantine-color-teal-light)' : undefined}
    >
      <Table.Td>
        <Text fw={600}>
          <DisplayName a={a} />
        </Text>
      </Table.Td>
      <Table.Td>
        <RoleBadge role={a.role} />
      </Table.Td>
      <Table.Td>
        <Ltr>{a.email}</Ltr>
      </Table.Td>
      <Table.Td>{a.phone ? <Ltr>{a.phone}</Ltr> : <Text c="dimmed">—</Text>}</Table.Td>
      <Table.Td>
        <AccountStatusBadges status={a.status} setupPending={a.setupPending} />
      </Table.Td>
    </Table.Tr>
  );
}
