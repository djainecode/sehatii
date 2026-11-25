import { Badge } from '@mantine/core';
import {
  IconCheck,
  IconCircleCheck,
  IconClockHour4,
  IconDoorEnter,
  IconHourglass,
  IconHourglassEmpty,
  IconBan,
  IconX,
  IconUserOff,
  IconCalendarOff,
} from '@tabler/icons-react';
import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import type { components } from '../api/schema';

type Status = components['schemas']['AppointmentStatus'];

// CMP-06: text + icon + shape, never colour alone. The five v1 statuses are solid; later tiers are dashed.
const MAP: Record<Status, { color: string; icon: ReactNode; variant: 'light' | 'outline'; dashed?: boolean }> = {
  CONFIRMED: { color: 'teal', icon: <IconCircleCheck size={14} />, variant: 'light' },
  COMPLETED: { color: 'gray', icon: <IconCheck size={14} />, variant: 'light' },
  NO_SHOW: { color: 'orange', icon: <IconUserOff size={14} />, variant: 'light' },
  CANCELLED_BY_PATIENT: { color: 'red', icon: <IconX size={14} />, variant: 'light' },
  CANCELLED_BY_DOCTOR: { color: 'red', icon: <IconCalendarOff size={14} />, variant: 'light' },
  CHECKED_IN: { color: 'blue', icon: <IconDoorEnter size={14} />, variant: 'outline', dashed: true },
  REQUESTED: { color: 'gray', icon: <IconClockHour4 size={14} />, variant: 'outline', dashed: true },
  HELD: { color: 'yellow', icon: <IconHourglass size={14} />, variant: 'outline', dashed: true },
  REJECTED: { color: 'red', icon: <IconBan size={14} />, variant: 'outline', dashed: true },
  EXPIRED: { color: 'gray', icon: <IconHourglassEmpty size={14} />, variant: 'outline', dashed: true },
};

export function StatusBadge({ status }: { status: Status }) {
  const { t } = useTranslation('shared');
  const m = MAP[status];
  return (
    <Badge
      color={m.color}
      variant={m.variant}
      leftSection={m.icon}
      styles={m.dashed ? { root: { borderStyle: 'dashed' } } : undefined}
    >
      {t(`status.${status}`)}
    </Badge>
  );
}

/** A separate chip, not a status: shown next to Confirmed once the patient used the reminder link. */
export function AttendanceChip() {
  const { t } = useTranslation('shared');
  return (
    <Badge color="teal" variant="outline" leftSection={<IconCheck size={14} />}>
      {t('status.attendanceConfirmed')}
    </Badge>
  );
}
