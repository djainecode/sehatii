import { Button, Group, Text } from '@mantine/core';
import { IconChevronLeft, IconChevronRight } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { DirIcon } from './DirIcon';

type Props = { page: number; totalPages: number; totalItems: number; onPage: (page: number) => void };

/** CMP-08's pager: previous, "Page 2 of 7", next, and the total. Previous and next swap in right-to-left. */
export function Pager({ page, totalPages, totalItems, onPage }: Props) {
  const { t } = useTranslation('shared');
  return (
    <Group justify="space-between" align="center" wrap="wrap">
      <Text size="sm" c="dimmed">
        {t('pager.results', { count: totalItems })}
      </Text>
      {totalPages > 1 && (
        <Group gap="xs" align="center">
          <Button
            variant="default"
            size="sm"
            disabled={page <= 1}
            onClick={() => onPage(page - 1)}
            aria-label={t('actions.previous')}
            style={{ minWidth: 'var(--touch-target)', minHeight: 'var(--touch-target)' }}
          >
            <DirIcon>
              <IconChevronLeft size={18} aria-hidden />
            </DirIcon>
          </Button>
          <Text size="sm" aria-live="polite">
            {t('pager.page', { page, total: totalPages })}
          </Text>
          <Button
            variant="default"
            size="sm"
            disabled={page >= totalPages}
            onClick={() => onPage(page + 1)}
            aria-label={t('actions.next')}
            style={{ minWidth: 'var(--touch-target)', minHeight: 'var(--touch-target)' }}
          >
            <DirIcon>
              <IconChevronRight size={18} aria-hidden />
            </DirIcon>
          </Button>
        </Group>
      )}
    </Group>
  );
}
