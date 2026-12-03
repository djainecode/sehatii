import { Badge } from '@mantine/core';
import { IconArrowBackUp, IconCheck, IconClockHour4, IconX } from '@tabler/icons-react';
import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import type { ApplicationStatus } from '../api/applications';

const MAP: Record<ApplicationStatus, { color: string; icon: ReactNode }> = {
  SUBMITTED: { color: 'blue', icon: <IconClockHour4 size={14} aria-hidden /> },
  APPROVED: { color: 'teal', icon: <IconCheck size={14} aria-hidden /> },
  REJECTED: { color: 'red', icon: <IconX size={14} aria-hidden /> },
  WITHDRAWN: { color: 'gray', icon: <IconArrowBackUp size={14} aria-hidden /> },
};

/** An application's status: text and icon, never colour alone. */
export function ApplicationStatusBadge({ status }: { status: ApplicationStatus }) {
  const { t } = useTranslation('admin');
  return (
    <Badge color={MAP[status].color} variant="light" leftSection={MAP[status].icon}>
      {t(`status.${status}`)}
    </Badge>
  );
}

/** Approved, setup link not used yet; "Link expired" when the 7 days are over. */
export function SetupBadge({ expiresAt }: { expiresAt: string | null }) {
  const { t } = useTranslation('admin');
  const expired = !!expiresAt && new Date(expiresAt).getTime() < Date.now();
  return (
    <Badge color={expired ? 'red' : 'yellow'} variant="outline" leftSection={expired ? <IconX size={14} aria-hidden /> : <IconClockHour4 size={14} aria-hidden />}>
      {expired ? t('setup.expired') : t('setup.pending')}
    </Badge>
  );
}
