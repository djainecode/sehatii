import { useState } from 'react';
import { Badge, Button, Card, Collapse, Group, Stack, Text, UnstyledButton } from '@mantine/core';
import { IconChevronDown, IconCircleCheck, IconCircleDashed } from '@tabler/icons-react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useSetupStatus, type SetupStatus } from '../api/agenda';

const TARGET: Record<SetupStatus['steps'][number]['key'], string> = {
  PROFILE: '/doctor/profile',
  OFFERING: '/doctor/offerings',
  WINDOWS: '/doctor/schedule',
  PUBLIC_PHONE: '/doctor/profile',
  SERVICES: '/doctor/services',
  POLICIES: '/doctor/policies',
};

/**
 * CMP-10: the doctor's setup checklist on DOC-02 (FR-OFF-14). Listed = approved, not suspended, at least one live offering.
 * Shown, collapsed, until the required steps are done; it comes back if a required step breaks (last window deleted).
 * A phone-only doctor has the public contact number instead of windows (the server sends the steps).
 */
export function SetupChecklist() {
  const { t } = useTranslation('doctorSchedule');
  const q = useSetupStatus();
  const [open, setOpen] = useState(false);

  // The checklist is a helper: while it loads or if it fails, the agenda stays usable.
  if (!q.data || q.data.listed) return null;
  const required = q.data.steps.filter((s) => s.importance === 'REQUIRED');
  const done = required.filter((s) => s.done).length;

  return (
    <Card withBorder padding="sm">
      <UnstyledButton onClick={() => setOpen((o) => !o)} aria-expanded={open} style={{ inlineSize: '100%', minHeight: 'var(--touch-target)' }}>
        <Group justify="space-between" wrap="nowrap">
          <Group gap="xs" wrap="wrap">
            <Text fw={600}>{t('checklist.title')}</Text>
            <Badge color="orange" variant="light">
              {t('checklist.notListed')}
            </Badge>
            <Text size="sm" c="dimmed">
              {t('checklist.progress', { done, total: required.length })}
            </Text>
          </Group>
          <IconChevronDown size={18} aria-hidden style={{ transform: open ? 'rotate(180deg)' : undefined }} />
        </Group>
      </UnstyledButton>
      <Collapse expanded={open}>
        <Stack gap="xs" mt="sm">
          <Text size="sm" c="dimmed">
            {t('checklist.help')}
          </Text>
          {q.data.steps.map((s) => (
            <Group key={s.key} justify="space-between" wrap="nowrap">
              <Group gap="xs" wrap="nowrap">
                {s.done ? (
                  <IconCircleCheck size={18} color="var(--mantine-color-teal-7)" aria-label={t('checklist.done')} />
                ) : (
                  <IconCircleDashed size={18} aria-label={t('checklist.todo')} />
                )}
                <div>
                  <Text size="sm">{t(`checklist.step.${s.key}`)}</Text>
                  <Text size="xs" c="dimmed">
                    {t(`checklist.importance.${s.importance}`)}
                  </Text>
                </div>
              </Group>
              {!s.done && (
                <Button component={Link} to={TARGET[s.key]} variant="default" size="xs" style={{ minHeight: 'var(--touch-target)' }}>
                  {t('checklist.open')}
                </Button>
              )}
            </Group>
          ))}
        </Stack>
      </Collapse>
    </Card>
  );
}
