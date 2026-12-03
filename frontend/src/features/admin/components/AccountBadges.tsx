import { Badge, Group } from '@mantine/core';
import { IconBan, IconCheck, IconClockHour4 } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import type { AccountStatus, Role } from '../api/accounts';

/** An account's status and setup state: text and icon, never colour alone. */
export function AccountStatusBadges({ status, setupPending }: { status: AccountStatus; setupPending: boolean }) {
  const { t } = useTranslation('admin');
  return (
    <Group gap={6} wrap="nowrap">
      {status === 'SUSPENDED' ? (
        <Badge color="red" variant="light" leftSection={<IconBan size={14} aria-hidden />}>
          {t('users.status.SUSPENDED')}
        </Badge>
      ) : setupPending ? (
        <Badge color="yellow" variant="outline" leftSection={<IconClockHour4 size={14} aria-hidden />}>
          {t('setup.pending')}
        </Badge>
      ) : (
        <Badge color="teal" variant="light" leftSection={<IconCheck size={14} aria-hidden />}>
          {t('users.status.ACTIVE')}
        </Badge>
      )}
    </Group>
  );
}

export function RoleBadge({ role }: { role: Role }) {
  const { t } = useTranslation('admin');
  return (
    <Badge color="gray" variant="default">
      {t(`users.role.${role}`)}
    </Badge>
  );
}
