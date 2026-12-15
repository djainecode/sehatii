import { Anchor, Badge } from '@mantine/core';
import { IconCalendar } from '@tabler/icons-react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useSession } from '../../../app/session';
import { useMyAppointments } from '../api/appointments';

/** The number of bookings, shown with the mock server only (the real list is upcoming appointments). */
function MockCount() {
  const q = useMyAppointments(1, 50);
  return q.data && q.data.totalItems > 0 ? (
    <Badge size="sm" circle ms={6}>
      {q.data.totalItems}
    </Badge>
  ) : null;
}

/** Header link to "My appointments": patients always; everyone with the mock server (no login screen there). */
export function MyAppointmentsLink() {
  const { t } = useTranslation();
  const { account } = useSession();
  if (account?.role !== 'PATIENT' && !__USE_MOCK__) return null;
  return (
    <Anchor component={Link} to="/appointments" size="sm" fw={500} style={{ display: 'inline-flex', alignItems: 'center', minHeight: 'var(--touch-target)', whiteSpace: 'nowrap' }}>
      <IconCalendar size={16} aria-hidden style={{ marginInlineEnd: 6 }} />
      {t('nav.myAppointments')}
      {__USE_MOCK__ && <MockCount />}
    </Anchor>
  );
}
