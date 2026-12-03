import { useEffect, useState } from 'react';
import { Button, Card, Checkbox, Container, Group, Modal, Select, Skeleton, Stack, Table, Text, TextInput, Title } from '@mantine/core';
import { IconSearch, IconUserPlus } from '@tabler/icons-react';
import { useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useAccounts, useCreateAdmin, type AccountStatus, type Role } from '../api/accounts';
import { AccountDrawer } from '../components/AccountDrawer';
import { UserCard, UserTableRow } from '../components/UserRow';
import { ApiError } from '../../../shared/api/errors';
import { EmptyState } from '../../../shared/ui/EmptyState';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Pager } from '../../../shared/ui/Pager';
import { useSavedToast } from '../../../shared/ui/SavedToast';
import { PAGE_SIZE } from '../../../shared/lib/config';
import { useIsWide } from '../../../shared/lib/useIsWide';

/** v1 roles; ASSISTANT joins in ST1. */
const ROLES: Role[] = ['PATIENT', 'DOCTOR', 'ADMIN'];
const STATUSES: AccountStatus[] = ['ACTIVE', 'SUSPENDED'];

/** EP-158: a new admin by email; the setup link is sent at once. */
function CreateAdminModal({ opened, onClose, onCreated }: { opened: boolean; onClose: () => void; onCreated: (email: string) => void }) {
  const { t } = useTranslation('admin');
  const { t: tc } = useTranslation();
  const create = useCreateAdmin();
  const [email, setEmail] = useState('');
  const e = create.error instanceof ApiError ? create.error : null;
  const fieldError =
    e?.code === 'EMAIL_TAKEN'
      ? tc('fieldErrors.EMAIL_TAKEN')
      : e?.fieldErrors.find((f) => f.field === 'email')
        ? tc(`fieldErrors.${e.fieldErrors.find((f) => f.field === 'email')!.code}`, { defaultValue: tc('fieldErrors.unknown') })
        : undefined;
  const close = () => {
    setEmail('');
    create.reset();
    onClose();
  };
  return (
    <Modal opened={opened} onClose={close} title={t('users.create.title')} centered closeOnClickOutside={!create.isPending}>
      <form
        onSubmit={(ev) => {
          ev.preventDefault();
          create.mutate(email.trim(), {
            onSuccess: () => {
              const sent = email.trim();
              setEmail('');
              onCreated(sent);
            },
          });
        }}
      >
        <Stack gap="sm">
          <Text size="sm" c="dimmed">
            {t('users.create.help')}
          </Text>
          <TextInput
            label={t('field.email')}
            type="email"
            dir="ltr"
            required
            maxLength={254}
            value={email}
            onChange={(ev) => {
              setEmail(ev.currentTarget.value);
              if (create.error) create.reset();
            }}
            error={fieldError}
            data-autofocus
          />
          {create.error && !fieldError ? <ErrorNotice error={create.error} /> : null}
          <Group justify="flex-end" gap="sm">
            <Button variant="default" onClick={close} disabled={create.isPending}>
              {tc('actions.cancel')}
            </Button>
            <Button type="submit" loading={create.isPending} disabled={!email.trim()}>
              {t('users.create.submit')}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}

/**
 * ADM-04: doctors and users, /admin/users?role=&status=&setup=&q=&page=. Identity data only in the list (CN4-11);
 * a row opens the drawer. The filters and the page live in the address.
 */
export default function UsersPage() {
  const { t } = useTranslation('admin');
  const wide = useIsWide();
  const [sp, setSp] = useSearchParams();
  const toast = useSavedToast();

  const role = ROLES.includes(sp.get('role') as Role) ? (sp.get('role') as Role) : undefined;
  const status = STATUSES.includes(sp.get('status') as AccountStatus) ? (sp.get('status') as AccountStatus) : undefined;
  const setupPending = sp.get('setup') === '1' ? true : undefined;
  const q = sp.get('q') ?? '';
  const rawPage = Number(sp.get('page'));
  const page = Number.isInteger(rawPage) && rawPage >= 1 ? rawPage : 1;
  const rawOpen = Number(sp.get('open'));
  const openId = Number.isInteger(rawOpen) && rawOpen >= 1 ? rawOpen : null;

  const [search, setSearch] = useState(q);
  const [creating, setCreating] = useState(false);
  useEffect(() => setSearch(q), [q]);

  const list = useAccounts({ role, status, setupPending, q, page, size: PAGE_SIZE });

  const go = (next: Record<string, string | undefined>) => {
    const merged: Record<string, string | undefined> = {
      role,
      status,
      setup: setupPending ? '1' : undefined,
      q: q || undefined,
      page: page > 1 ? String(page) : undefined,
      open: openId ? String(openId) : undefined,
      ...next,
    };
    const params: Record<string, string> = {};
    for (const [k, v] of Object.entries(merged)) if (v) params[k] = v;
    setSp(params);
  };
  const filter = (next: Record<string, string | undefined>) => go({ ...next, page: undefined, open: undefined });

  // A search starts with 2 characters (EP-154); 1 character is ignored, not sent.
  const submitSearch = () => {
    const term = search.trim();
    if (term.length === 1) return;
    filter({ q: term || undefined });
  };

  const items = list.data?.items ?? [];
  const content = list.isLoading ? (
    <Stack gap="sm" aria-busy="true" aria-label={t('loading')}>
      {[0, 1, 2].map((i) => (
        <Skeleton key={i} height={72} radius="md" />
      ))}
    </Stack>
  ) : list.error ? (
    <ErrorNotice error={list.error} onRetry={() => void list.refetch()} />
  ) : items.length === 0 ? (
    <EmptyState title={t('users.emptyTitle')} body={q ? t('users.emptySearch', { q }) : undefined} />
  ) : wide ? (
    <Table highlightOnHover verticalSpacing="sm">
      <Table.Thead>
        <Table.Tr>
          <Table.Th>{t('users.col.name')}</Table.Th>
          <Table.Th>{t('users.col.role')}</Table.Th>
          <Table.Th>{t('users.col.email')}</Table.Th>
          <Table.Th>{t('users.col.phone')}</Table.Th>
          <Table.Th>{t('users.col.status')}</Table.Th>
        </Table.Tr>
      </Table.Thead>
      <Table.Tbody>
        {items.map((a) => (
          <UserTableRow key={a.id} account={a} selected={a.id === openId} onOpen={(x) => go({ open: String(x.id) })} />
        ))}
      </Table.Tbody>
    </Table>
  ) : (
    <Stack gap="xs">
      {items.map((a) => (
        <Card key={a.id} withBorder padding={0}>
          <UserCard account={a} selected={a.id === openId} onOpen={(x) => go({ open: String(x.id) })} />
        </Card>
      ))}
    </Stack>
  );

  return (
    <Container size="xl" py="lg" w="100%">
      <Stack gap="md">
        <Group justify="space-between" align="flex-end" wrap="wrap" gap="sm">
          <div>
            <Title order={1} fz="h2">
              {t('users.title')}
            </Title>
            <Text c="dimmed">{t('users.subtitle')}</Text>
          </div>
          <Button leftSection={<IconUserPlus size={16} aria-hidden />} onClick={() => setCreating(true)}>
            {t('users.create.open')}
          </Button>
        </Group>

        <Group align="flex-end" gap="sm" wrap="wrap">
          <form
            onSubmit={(e) => {
              e.preventDefault();
              submitSearch();
            }}
            style={{ flex: '1 1 260px' }}
            role="search"
          >
            <TextInput
              label={t('users.search')}
              description={t('users.searchHelp')}
              inputWrapperOrder={['label', 'input', 'description']}
              leftSection={<IconSearch size={16} aria-hidden />}
              maxLength={60}
              value={search}
              onChange={(e) => setSearch(e.currentTarget.value)}
              onBlur={submitSearch}
            />
          </form>
          <Select
            label={t('users.col.role')}
            data={[{ value: '', label: t('users.allRoles') }, ...ROLES.map((r) => ({ value: r, label: t(`users.role.${r}`) }))]}
            value={role ?? ''}
            onChange={(v) => filter({ role: v || undefined })}
            allowDeselect={false}
            w={180}
          />
          <Select
            label={t('users.col.status')}
            data={[{ value: '', label: t('users.allStatuses') }, ...STATUSES.map((s) => ({ value: s, label: t(`users.status.${s}`) }))]}
            value={status ?? ''}
            onChange={(v) => filter({ status: v || undefined })}
            allowDeselect={false}
            w={180}
          />
          <Checkbox
            label={t('setup.pending')}
            checked={!!setupPending}
            onChange={(e) => filter({ setup: e.currentTarget.checked ? '1' : undefined })}
            mb={8}
          />
        </Group>

        {content}
        {list.data && list.data.totalPages > 1 && (
          <Pager page={page} totalPages={list.data.totalPages} totalItems={list.data.totalItems} onPage={(p) => go({ page: p > 1 ? String(p) : undefined })} />
        )}
      </Stack>

      <AccountDrawer id={openId} onClose={() => go({ open: undefined })} onDone={(m) => toast.show(m)} />
      <CreateAdminModal
        opened={creating}
        onClose={() => setCreating(false)}
        onCreated={(email) => {
          setCreating(false);
          toast.show(t('users.create.done', { email }));
        }}
      />
      {toast.node}
    </Container>
  );
}
