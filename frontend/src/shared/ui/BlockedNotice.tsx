import { Alert, Anchor, Stack, Text } from '@mantine/core';
import { IconChevronRight, IconLock } from '@tabler/icons-react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { DirIcon } from './DirIcon';

type Props = {
  /** The translated message, with the count. */
  message: string;
  /** What to do, for example "Cancel them first, then edit or delete it." */
  action?: string;
  /** The first booked date (yyyy-MM-dd) from the error params: the link opens the agenda on that day. */
  agendaDate?: string | null;
};

/**
 * CMP-D3: refused because of booked appointments. One shape for the five refusals (window, day off, offering,
 * slot length, mode). Shown inside the dialog or form that was refused; it never replaces the form.
 * The agenda link carries the date only (batch 3, correction CN-5).
 */
export function BlockedNotice({ message, action, agendaDate }: Props) {
  const { t } = useTranslation('practiceUi');
  return (
    <Alert color="yellow" variant="light" icon={<IconLock size={18} aria-hidden />} role="alert">
      <Stack gap={4}>
        <Text size="sm">{message}</Text>
        {action && <Text size="sm">{action}</Text>}
        {agendaDate && (
          <Anchor component={Link} to={`/doctor/agenda?view=day&date=${agendaDate}`} size="sm" fw={500}>
            {t('blocked.openAgenda')}{' '}
            <DirIcon>
              <IconChevronRight size={14} aria-hidden />
            </DirIcon>
          </Anchor>
        )}
      </Stack>
    </Alert>
  );
}
