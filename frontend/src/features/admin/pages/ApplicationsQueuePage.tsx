import { Container, Group, SegmentedControl, Select, Stack, Text, Title } from '@mantine/core';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useApplications, type ApplicationListItem, type ApplicationStatus } from '../api/applications';
import { ApplicationStatusBadge, SetupBadge } from '../components/ApplicationStatusBadge';
import { PaginatedList } from '../../../shared/ui/PaginatedList';
import { EmptyState } from '../../../shared/ui/EmptyState';
import { Ltr, Name } from '../../../shared/ui/Ltr';
import { formatDate } from '../../../shared/lib/format';
import { PAGE_SIZE } from '../../../shared/lib/config';

type View = 'submitted' | 'setup' | 'all';
const VIEWS: View[] = ['submitted', 'setup', 'all'];
const STATUSES: ApplicationStatus[] = ['SUBMITTED', 'APPROVED', 'REJECTED', 'WITHDRAWN'];

/** ADM-02: applications queue, /admin/applications?status=. Three views (W-76); the view and page live in the address. */
export default function ApplicationsQueuePage() {
  const { t } = useTranslation('admin');
  const navigate = useNavigate();
  const [sp, setSp] = useSearchParams();

  const view: View = VIEWS.includes(sp.get('status') as View) ? (sp.get('status') as View) : 'submitted';
  const rawFilter = sp.get('filter') as ApplicationStatus | null;
  const filter = rawFilter && STATUSES.includes(rawFilter) ? rawFilter : null;
  const rawPage = Number(sp.get('page'));
  const page = Number.isInteger(rawPage) && rawPage >= 1 ? rawPage : 1;

  const q = useApplications({
    status: view === 'submitted' ? 'SUBMITTED' : view === 'all' ? filter ?? undefined : undefined,
    setupPending: view === 'setup' ? true : undefined,
    page,
    size: PAGE_SIZE,
  });

  const go = (next: { view?: View; filter?: ApplicationStatus | null; page?: number }) => {
    const v = next.view ?? view;
    const params: Record<string, string> = { status: v };
    const f = next.filter === undefined ? filter : next.filter;
    if (v === 'all' && f) params.filter = f;
    if (next.page && next.page > 1) params.page = String(next.page);
    setSp(params);
  };

  const name = (a: ApplicationListItem) => (
    <>
      <Name>{a.firstName}</Name> <Name>{a.familyName}</Name>
    </>
  );
  const sentLine = (a: ApplicationListItem) =>
    view === 'setup' && a.setupLinkSentAt ? (
      <>
        {t('queue.linkSent')} <Ltr>{formatDate(a.setupLinkSentAt)}</Ltr>
      </>
    ) : (
      <>
        {t('queue.sent')} <Ltr>{formatDate(a.submittedAt)}</Ltr>
      </>
    );
  const badges = (a: ApplicationListItem) => (
    <Group gap="xs">
      <ApplicationStatusBadge status={a.status} />
      {a.status === 'APPROVED' && a.setupLinkSentAt && <SetupBadge expiresAt={a.setupLinkExpiresAt} />}
    </Group>
  );

  return (
    <Container size="lg" py="lg">
      <Stack gap="md">
        <div>
          <Title order={1} fz="h2">
            {t('queue.title')}
          </Title>
          <Text c="dimmed">{t('queue.subtitle')}</Text>
        </div>

        <Group justify="space-between" align="flex-end" wrap="wrap" gap="sm">
          <SegmentedControl
            value={view}
            onChange={(v) => go({ view: v as View, filter: null, page: 1 })}
            data={VIEWS.map((v) => ({ value: v, label: t(`queue.view.${v}`) }))}
            aria-label={t('queue.viewLabel')}
          />
          {view === 'all' && (
            <Select
              label={t('queue.statusFilter')}
              data={[{ value: '', label: t('queue.allStatuses') }, ...STATUSES.map((s) => ({ value: s, label: t(`status.${s}`) }))]}
              value={filter ?? ''}
              onChange={(v) => go({ filter: (v || null) as ApplicationStatus | null, page: 1 })}
              allowDeselect={false}
              w={220}
            />
          )}
        </Group>

        <PaginatedList<ApplicationListItem>
          items={q.data?.items}
          page={page}
          totalPages={q.data?.totalPages ?? 0}
          totalItems={q.data?.totalItems ?? 0}
          isLoading={q.isLoading}
          error={q.error}
          onRetry={() => void q.refetch()}
          onPage={(p) => go({ page: p })}
          getKey={(a) => a.id}
          rowHref={(a) => `/admin/applications/${a.id}`}
          onOpen={(a) => navigate(`/admin/applications/${a.id}`)}
          renderCard={(a) => (
            <Group justify="space-between" align="flex-start" wrap="nowrap">
              <Stack gap={2} style={{ minWidth: 0 }}>
                <Text fw={600}>{name(a)}</Text>
                <Text size="sm" c="dimmed">
                  {a.specialtyLabel} · {a.wilayaLabel}
                </Text>
                <Text size="sm">{sentLine(a)}</Text>
              </Stack>
              {badges(a)}
            </Group>
          )}
          columns={[
            { header: t('queue.col.applicant'), render: (a) => <Text fw={600}>{name(a)}</Text> },
            { header: t('queue.col.specialty'), render: (a) => a.specialtyLabel },
            { header: t('queue.col.wilaya'), render: (a) => a.wilayaLabel },
            {
              header: view === 'setup' ? t('queue.col.linkSent') : t('queue.col.sent'),
              render: (a) => <Ltr>{formatDate(view === 'setup' && a.setupLinkSentAt ? a.setupLinkSentAt : a.submittedAt)}</Ltr>,
            },
            { header: t('queue.col.status'), render: badges },
          ]}
          empty={
            <EmptyState
              title={view === 'setup' ? t('queue.emptySetup') : t('queue.emptyTitle')}
              body={view === 'submitted' ? t('queue.emptyBody') : undefined}
            />
          }
        />
      </Stack>
    </Container>
  );
}
