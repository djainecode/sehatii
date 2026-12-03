import { useEffect, useState } from 'react';
import { Badge, Button, Card, Container, Group, Select, Skeleton, Stack, Table, Text, TextInput, Title } from '@mantine/core';
import { useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useAuditActions, useAuditEntries, type AuditEntry } from '../api/audit';
import { EmptyState } from '../../../shared/ui/EmptyState';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr } from '../../../shared/ui/Ltr';
import { Pager } from '../../../shared/ui/Pager';
import { addDaysLocal, formatDate, formatTime, todayLocal } from '../../../shared/lib/format';
import { PAGE_SIZE } from '../../../shared/lib/config';
import { useIsWide } from '../../../shared/lib/useIsWide';

const isDate = (v: string | null): v is string => !!v && /^\d{4}-\d{2}-\d{2}$/.test(v);

/** The action in words when the screen knows the code; any other code as is (RV-16). */
function useActionLabel() {
  const { t } = useTranslation('admin');
  return (code: string) => t(`audit.action.${code}`, { defaultValue: code });
}

function Actor({ e }: { e: AuditEntry }) {
  const { t } = useTranslation('admin');
  if (!e.actor.email && !e.actor.role) return <Text span c="dimmed">{t('audit.system')}</Text>;
  return (
    <>
      {e.actor.email ? <Ltr>{e.actor.email}</Ltr> : '—'}
      {e.actor.role && (
        <Badge ms={6} size="xs" variant="default">
          {t(`users.role.${e.actor.role}`)}
        </Badge>
      )}
    </>
  );
}

/**
 * ADM-07: audit log, /admin/audit?action=&actor=&from=&to=&page=. Newest first, read only (FR-ADM-05). The summary is
 * written once in English and shown as is (RV-16). Dates default to the last 7 days, at most 12 months back (BR-31).
 */
export default function AuditLogPage() {
  const { t } = useTranslation('admin');
  const wide = useIsWide();
  const actionLabel = useActionLabel();
  const [sp, setSp] = useSearchParams();
  const today = todayLocal();
  const earliest = addDaysLocal(today, -365);

  const action = sp.get('action') ?? undefined;
  const actor = sp.get('actor') ?? '';
  const from = isDate(sp.get('from')) ? sp.get('from')! : addDaysLocal(today, -6);
  const to = isDate(sp.get('to')) ? sp.get('to')! : today;
  const rawPage = Number(sp.get('page'));
  const page = Number.isInteger(rawPage) && rawPage >= 1 ? rawPage : 1;

  const [actorInput, setActorInput] = useState(actor);
  useEffect(() => setActorInput(actor), [actor]);

  const actions = useAuditActions();
  const list = useAuditEntries({ action, actorEmail: actor || undefined, from, to, page, size: PAGE_SIZE });

  const go = (next: Record<string, string | undefined>) => {
    const merged: Record<string, string | undefined> = {
      action,
      actor: actor || undefined,
      from: sp.get('from') ?? undefined,
      to: sp.get('to') ?? undefined,
      page: undefined,
      ...next,
    };
    const params: Record<string, string> = {};
    for (const [k, v] of Object.entries(merged)) if (v) params[k] = v;
    setSp(params);
  };

  const items = list.data?.items ?? [];
  const content = list.isLoading ? (
    <Stack gap="xs" aria-busy="true" aria-label={t('loading')}>
      {[0, 1, 2, 3].map((i) => (
        <Skeleton key={i} height={48} />
      ))}
    </Stack>
  ) : list.error ? (
    <ErrorNotice error={list.error} onRetry={() => void list.refetch()} />
  ) : items.length === 0 ? (
    <EmptyState title={t('audit.empty')} body={t('audit.emptyBody')} />
  ) : wide ? (
    <Table.ScrollContainer minWidth={860}>
      <Table striped verticalSpacing="xs">
        <Table.Thead>
          <Table.Tr>
            <Table.Th>{t('audit.col.when')}</Table.Th>
            <Table.Th>{t('audit.col.actor')}</Table.Th>
            <Table.Th>{t('audit.col.action')}</Table.Th>
            <Table.Th>{t('audit.col.entity')}</Table.Th>
            <Table.Th>{t('audit.col.summary')}</Table.Th>
            <Table.Th>{t('audit.col.ip')}</Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {items.map((e) => (
            <Table.Tr key={e.id}>
              <Table.Td style={{ whiteSpace: 'nowrap' }}>
                <Ltr>{`${formatDate(e.at)} ${formatTime(e.at)}`}</Ltr>
              </Table.Td>
              <Table.Td>
                <Actor e={e} />
              </Table.Td>
              <Table.Td>{actionLabel(e.action)}</Table.Td>
              <Table.Td>
                <Ltr>{e.entity.id ? `${e.entity.type} #${e.entity.id}` : e.entity.type}</Ltr>
              </Table.Td>
              <Table.Td lang="en" dir="ltr">
                {e.summary}
              </Table.Td>
              <Table.Td>{e.ip ? <Ltr>{e.ip}</Ltr> : '—'}</Table.Td>
            </Table.Tr>
          ))}
        </Table.Tbody>
      </Table>
    </Table.ScrollContainer>
  ) : (
    <Stack gap="xs">
      {items.map((e) => (
        <Card key={e.id} withBorder padding="sm">
          <Stack gap={2}>
            <Group justify="space-between" wrap="nowrap">
              <Text fw={600} size="sm">
                {actionLabel(e.action)}
              </Text>
              <Text size="xs" c="dimmed">
                <Ltr>{`${formatDate(e.at)} ${formatTime(e.at)}`}</Ltr>
              </Text>
            </Group>
            <Text size="sm" component="div">
              <Actor e={e} />
            </Text>
            <Text size="sm" lang="en" dir="ltr">
              {e.summary}
            </Text>
            <Text size="xs" c="dimmed">
              <Ltr>{e.entity.id ? `${e.entity.type} #${e.entity.id}` : e.entity.type}</Ltr>
              {e.ip && (
                <>
                  {' · '}
                  <Ltr>{e.ip}</Ltr>
                </>
              )}
            </Text>
          </Stack>
        </Card>
      ))}
    </Stack>
  );

  return (
    <Container size="xl" py="lg" w="100%">
      <Stack gap="md">
        <div>
          <Title order={1} fz="h2">
            {t('audit.title')}
          </Title>
          <Text c="dimmed">{t('audit.subtitle')}</Text>
        </div>

        <Group align="flex-end" gap="sm" wrap="wrap">
          <Select
            label={t('audit.col.action')}
            searchable
            data={[{ value: '', label: t('audit.allActions') }, ...(actions.data?.items ?? []).map((a) => ({ value: a, label: actionLabel(a) }))]}
            value={action ?? ''}
            onChange={(v) => go({ action: v || undefined })}
            allowDeselect={false}
            w={240}
            maw="100%"
          />
          <form
            onSubmit={(e) => {
              e.preventDefault();
              go({ actor: actorInput.trim() || undefined });
            }}
            role="search"
          >
            <TextInput
              label={t('audit.actorEmail')}
              type="email"
              dir="ltr"
              maxLength={254}
              value={actorInput}
              onChange={(e) => setActorInput(e.currentTarget.value)}
              onBlur={() => actorInput.trim() !== actor && go({ actor: actorInput.trim() || undefined })}
              w={260}
              maw="100%"
            />
          </form>
          <TextInput
            label={t('audit.from')}
            type="date"
            dir="ltr"
            min={earliest}
            max={to}
            value={from}
            onChange={(e) => isDate(e.currentTarget.value) && go({ from: e.currentTarget.value })}
            w={170}
          />
          <TextInput
            label={t('audit.to')}
            type="date"
            dir="ltr"
            min={from}
            max={today}
            value={to}
            onChange={(e) => isDate(e.currentTarget.value) && go({ to: e.currentTarget.value })}
            w={170}
          />
          {(action || actor || sp.get('from') || sp.get('to')) && (
            <Button variant="subtle" onClick={() => setSp({})}>
              {t('audit.reset')}
            </Button>
          )}
        </Group>
        <Text size="xs" c="dimmed">
          {t('audit.retention')}
        </Text>

        {content}
        {list.data && list.data.totalPages > 1 && (
          <Pager
            page={page}
            totalPages={list.data.totalPages}
            totalItems={list.data.totalItems}
            onPage={(p) => go({ page: p > 1 ? String(p) : undefined })}
          />
        )}
      </Stack>
    </Container>
  );
}
