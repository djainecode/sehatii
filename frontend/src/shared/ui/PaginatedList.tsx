import type { ReactNode } from 'react';
import { Anchor, Button, Card, Skeleton, Stack, Table } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { ErrorNotice } from './ErrorNotice';
import { Pager } from './Pager';
import { useIsWide } from '../lib/useIsWide';

export type Column<T> = { header: string; render: (item: T) => ReactNode };

type Props<T> = {
  items: T[] | undefined;
  page: number;
  totalPages: number;
  totalItems: number;
  isLoading: boolean;
  error: unknown;
  onRetry: () => void;
  onPage: (page: number) => void;
  /** Phone: a card per row. */
  renderCard: (item: T) => ReactNode;
  /** Wide: a table with these columns. */
  columns: Column<T>[];
  /** Where a row opens; the whole card or row is the link. */
  rowHref: (item: T) => string;
  onOpen: (item: T) => void;
  getKey: (item: T) => string | number;
  empty: ReactNode;
  /** Shown under the list (e.g. a hint). */
  footer?: ReactNode;
};

/** CMP-08: phone shows cards, wide shows a table; same pager, page number lives in the address. */
export function PaginatedList<T>(p: Props<T>) {
  const { t } = useTranslation('shared');
  const wide = useIsWide();

  if (p.isLoading) {
    return (
      <Stack gap="sm" aria-busy="true" aria-label={t('loading')}>
        {[0, 1, 2].map((i) => (
          <Skeleton key={i} height={88} radius="md" />
        ))}
      </Stack>
    );
  }
  if (p.error) return <ErrorNotice error={p.error} onRetry={p.onRetry} />;

  // A page beyond the last shows the empty state with a link to page 1.
  if (!p.items || p.items.length === 0) {
    return (
      <Stack align="center" gap="sm">
        {p.empty}
        {p.page > 1 && p.totalPages > 0 && (
          <Button variant="light" onClick={() => p.onPage(1)}>
            {t('pager.backToFirst')}
          </Button>
        )}
      </Stack>
    );
  }

  return (
    <Stack gap="md">
      {wide ? (
        <Table highlightOnHover verticalSpacing="sm">
          <Table.Thead>
            <Table.Tr>
              {p.columns.map((c) => (
                <Table.Th key={c.header}>{c.header}</Table.Th>
              ))}
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {p.items.map((item) => (
              <Table.Tr key={p.getKey(item)} style={{ cursor: 'pointer' }} onClick={() => p.onOpen(item)}>
                {p.columns.map((c, i) => (
                  <Table.Td key={c.header}>
                    {i === 0 ? (
                      <Anchor
                        href={p.rowHref(item)}
                        onClick={(e) => {
                          e.preventDefault();
                          e.stopPropagation();
                          p.onOpen(item);
                        }}
                        c="inherit"
                        underline="never"
                      >
                        {c.render(item)}
                      </Anchor>
                    ) : (
                      c.render(item)
                    )}
                  </Table.Td>
                ))}
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      ) : (
        <Stack gap="sm" component="ul" p={0} m={0} style={{ listStyle: 'none' }}>
          {p.items.map((item) => (
            <li key={p.getKey(item)}>
              <Card
                withBorder
                component="a"
                href={p.rowHref(item)}
                onClick={(e: React.MouseEvent) => {
                  e.preventDefault();
                  p.onOpen(item);
                }}
                padding="md"
                style={{ minHeight: 'var(--touch-target)', display: 'block' }}
              >
                {p.renderCard(item)}
              </Card>
            </li>
          ))}
        </Stack>
      )}

      <Pager page={p.page} totalPages={p.totalPages} totalItems={p.totalItems} onPage={p.onPage} />
      {p.footer}
    </Stack>
  );
}
