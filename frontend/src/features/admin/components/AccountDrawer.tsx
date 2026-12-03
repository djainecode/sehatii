import { useState, type ReactNode } from 'react';
import {
  Alert,
  Anchor,
  Button,
  Divider,
  Drawer,
  Group,
  Modal,
  Select,
  Skeleton,
  Stack,
  Text,
  TextInput,
  Textarea,
  Title,
} from '@mantine/core';
import { IconCheck, IconInfoCircle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import {
  useAccount,
  useAdminDoctor,
  useCancelAllFuture,
  useFutureAppointments,
  useReactivateAccount,
  useResendAccountSetupLink,
  useSuspendAccount,
  useUpdateLockedFields,
  type AccountDetail,
  type AdminDoctor,
} from '../api/accounts';
import { AccountStatusBadges, RoleBadge } from './AccountBadges';
import { useSpecialties } from '../../search/api/reference';
import { useSession } from '../../../app/session';
import { ApiError } from '../../../shared/api/errors';
import { ConfirmSheet } from '../../../shared/ui/ConfirmSheet';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr, Name } from '../../../shared/ui/Ltr';
import { formatDate, formatDayTime } from '../../../shared/lib/format';
import { useIsWide } from '../../../shared/lib/useIsWide';

const REASON_MAX = 300;

function Line({ label, children }: { label: string; children: ReactNode }) {
  return (
    <Group gap="xs" align="baseline" wrap="nowrap">
      <Text size="sm" c="dimmed" miw={120}>
        {label}
      </Text>
      <Text size="sm" style={{ minWidth: 0, overflowWrap: 'anywhere' }}>
        {children}
      </Text>
    </Group>
  );
}

/** EP-159: the doctor's locked fields, on the doctor's request (FR-DOC-08). The slug never changes. */
function LockedFieldsModal({ doctor, opened, onClose, onSaved }: { doctor: AdminDoctor; opened: boolean; onClose: () => void; onSaved: () => void }) {
  const { t } = useTranslation('admin');
  const { t: tc } = useTranslation();
  const specialties = useSpecialties();
  const save = useUpdateLockedFields(doctor.accountId);
  const [v, setV] = useState({
    firstName: doctor.firstName,
    familyName: doctor.familyName,
    specialtyCode: doctor.specialty.code,
    licenceNumber: doctor.licenceNumber,
    note: '',
  });
  const fe = (field: string) => {
    const e = save.error instanceof ApiError ? save.error : null;
    if (!e) return undefined;
    if (field === 'licenceNumber' && e.code === 'LICENCE_NUMBER_TAKEN') return tc('fieldErrors.LICENCE_NUMBER_TAKEN');
    const f = e.fieldErrors.find((x) => x.field === field);
    return f ? tc(`fieldErrors.${f.code}`, { defaultValue: tc('fieldErrors.unknown') }) : undefined;
  };
  const placed = save.error instanceof ApiError && (save.error.code === 'LICENCE_NUMBER_TAKEN' || save.error.fieldErrors.length > 0);
  const specialtyChanged = v.specialtyCode !== doctor.specialty.code;

  return (
    <Modal opened={opened} onClose={onClose} title={t('users.locked.title')} centered closeOnClickOutside={!save.isPending}>
      <Stack gap="sm">
        <Text size="sm" c="dimmed">
          {t('users.locked.help')}
        </Text>
        <TextInput label={t('users.locked.firstName')} required maxLength={60} value={v.firstName} onChange={(e) => setV({ ...v, firstName: e.currentTarget.value })} error={fe('firstName')} />
        <TextInput label={t('users.locked.familyName')} required maxLength={60} value={v.familyName} onChange={(e) => setV({ ...v, familyName: e.currentTarget.value })} error={fe('familyName')} />
        <Select
          label={t('field.specialty')}
          required
          searchable
          data={
            specialties.data?.some((s) => s.code === doctor.specialty.code)
              ? specialties.data.map((s) => ({ value: s.code, label: s.label }))
              : [{ value: doctor.specialty.code, label: doctor.specialty.label }, ...(specialties.data ?? []).map((s) => ({ value: s.code, label: s.label }))]
          }
          value={v.specialtyCode}
          onChange={(x) => x && setV({ ...v, specialtyCode: x })}
          allowDeselect={false}
          error={fe('specialtyCode')}
        />
        {specialtyChanged && (
          <Alert color="yellow" icon={<IconInfoCircle aria-hidden />}>
            {t('users.locked.specialtyWarning')}
          </Alert>
        )}
        <TextInput
          label={t('field.licenceNumber')}
          required
          dir="ltr"
          maxLength={40}
          value={v.licenceNumber}
          onChange={(e) => setV({ ...v, licenceNumber: e.currentTarget.value })}
          error={fe('licenceNumber')}
        />
        <Textarea
          label={t('users.locked.note')}
          description={t('users.locked.noteHelp')}
          maxLength={REASON_MAX}
          autosize
          minRows={2}
          value={v.note}
          onChange={(e) => setV({ ...v, note: e.currentTarget.value })}
        />
        {save.error && !placed ? <ErrorNotice error={save.error} /> : null}
        <Group justify="flex-end" gap="sm">
          <Button variant="default" onClick={onClose} disabled={save.isPending}>
            {tc('actions.cancel')}
          </Button>
          <Button
            loading={save.isPending}
            disabled={!v.firstName.trim() || !v.familyName.trim() || !v.licenceNumber.trim()}
            onClick={() =>
              save.mutate(
                {
                  firstName: v.firstName.trim(),
                  familyName: v.familyName.trim(),
                  specialtyCode: v.specialtyCode,
                  licenceNumber: v.licenceNumber.trim(),
                  note: v.note.trim() || null,
                },
                { onSuccess: onSaved },
              )
            }
          >
            {t('users.locked.save')}
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}

/** The doctor part of the drawer: EP-164, the locked-field form and the cancel-all (EP-160, EP-161). */
function DoctorPart({ account, onDone }: { account: AccountDetail; onDone: (message: string) => void }) {
  const { t, i18n } = useTranslation('admin');
  const doctor = useAdminDoctor(account.id);
  const suspended = account.status === 'SUSPENDED';
  const future = useFutureAppointments(account.id, suspended);
  const cancelAll = useCancelAllFuture(account.id);
  const [editing, setEditing] = useState(false);
  const [confirming, setConfirming] = useState(false);

  if (doctor.isLoading) return <Skeleton height={120} />;
  if (doctor.error || !doctor.data) return <ErrorNotice error={doctor.error} onRetry={() => void doctor.refetch()} />;
  const d = doctor.data;

  return (
    <Stack gap="xs">
      <Title order={3} fz="h5">
        {t('users.doctorPart')}
      </Title>
      <Line label={t('field.specialty')}>{d.specialty.label}</Line>
      <Line label={t('field.licenceNumber')}>
        <Ltr>{d.licenceNumber}</Ltr>
      </Line>
      <Line label={t('users.slug')}>
        <Anchor href={`/doctors/${d.slug}`} target="_blank" rel="noopener">
          <Ltr>{d.slug}</Ltr>
        </Anchor>
      </Line>
      <Line label={t('users.listed')}>{d.listed ? t('users.listedYes') : t('users.listedNo')}</Line>
      <Line label={t('users.verified')}>
        <Ltr>{formatDate(d.verifiedAt)}</Ltr> · <Ltr>{d.verifiedBy}</Ltr>
      </Line>
      <Group>
        <Button variant="light" size="sm" onClick={() => setEditing(true)}>
          {t('users.locked.open')}
        </Button>
      </Group>
      {editing && (
        <LockedFieldsModal
          doctor={d}
          opened={editing}
          onClose={() => setEditing(false)}
          onSaved={() => {
            setEditing(false);
            onDone(t('users.locked.saved'));
          }}
        />
      )}

      {suspended && (
        <>
          <Divider my="xs" />
          <Title order={3} fz="h5">
            {t('users.future.title')}
          </Title>
          {future.isLoading ? (
            <Skeleton height={40} />
          ) : future.error || !future.data ? (
            <ErrorNotice error={future.error} onRetry={() => void future.refetch()} />
          ) : future.data.count === 0 ? (
            <Text size="sm" c="dimmed">
              {t('users.future.none')}
            </Text>
          ) : (
            <>
              <Text size="sm">
                {t('users.future.summary', { count: future.data.count })}{' '}
                {future.data.first && future.data.last && (
                  <>
                    <Ltr>{formatDayTime(i18n.language, future.data.first)}</Ltr> – <Ltr>{formatDayTime(i18n.language, future.data.last)}</Ltr>
                  </>
                )}
              </Text>
              <Group>
                <Button color="red" variant="light" size="sm" onClick={() => setConfirming(true)}>
                  {t('users.future.cancelAll', { count: future.data.count })}
                </Button>
              </Group>
              <ConfirmSheet
                opened={confirming}
                onClose={() => {
                  setConfirming(false);
                  cancelAll.reset();
                }}
                title={t('users.future.confirmTitle', { count: future.data.count })}
                context={t('users.future.confirmBody')}
                confirmLabel={t('users.future.confirm')}
                keepLabel={t('users.keep')}
                pending={cancelAll.isPending}
                error={cancelAll.error}
                reason={{ label: t('users.reason'), helper: t('users.future.reasonHelp'), maxLength: REASON_MAX }}
                onConfirm={(reason) =>
                  cancelAll.mutate(reason ?? '', {
                    onSuccess: (r) => {
                      setConfirming(false);
                      onDone(t('users.future.done', { count: r.cancelled }));
                    },
                  })
                }
              />
            </>
          )}
        </>
      )}
    </Stack>
  );
}

function AccountBody({ id, onDone }: { id: number; onDone: (message: string) => void }) {
  const { t } = useTranslation('admin');
  const { account: me } = useSession();
  const q = useAccount(id);
  const suspend = useSuspendAccount(id);
  const reactivate = useReactivateAccount(id);
  const resend = useResendAccountSetupLink(id);
  const [confirm, setConfirm] = useState<'suspend' | 'reactivate' | null>(null);

  if (q.isLoading) {
    return (
      <Stack gap="sm" aria-busy="true">
        <Skeleton height={28} />
        <Skeleton height={120} />
      </Stack>
    );
  }
  if (q.error || !q.data) return <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />;
  const a = q.data;
  const self = me?.accountId === a.id;
  const action = confirm === 'suspend' ? suspend : reactivate;

  return (
    <Stack gap="md">
      <Stack gap={4}>
        <Title order={2} fz="h4">
          {a.role === 'ADMIN' ? <Ltr>{a.displayName}</Ltr> : <Name>{a.displayName}</Name>}
        </Title>
        <Group gap={6}>
          <RoleBadge role={a.role} />
          <AccountStatusBadges status={a.status} setupPending={a.setupPending} />
        </Group>
      </Stack>
      <Stack gap="xs">
        <Line label={t('field.email')}>
          <Ltr>{a.email}</Ltr>
        </Line>
        <Line label={t('field.phone')}>{a.phone ? <Ltr>{a.phone}</Ltr> : '—'}</Line>
        <Line label={t('users.created')}>
          <Ltr>{formatDate(a.createdAt)}</Ltr>
        </Line>
        {a.suspension && (
          <Alert color="red" variant="light" title={t('users.suspendedOn', { date: formatDate(a.suspension.at) })}>
            <Text size="sm">
              {t('users.by')} <Ltr>{a.suspension.by}</Ltr>
            </Text>
            <Text size="sm">
              {t('users.reason')}: {a.suspension.reason}
            </Text>
          </Alert>
        )}
        {a.setupPending && a.setupLink && (
          <Line label={t('users.setupLink')}>
            {a.setupLink.sentAt ? (
              <>
                {t('queue.linkSent')} <Ltr>{formatDate(a.setupLink.sentAt)}</Ltr>
                {a.setupLink.expiresAt && (
                  <>
                    {' · '}
                    {t('users.expires')} <Ltr>{formatDate(a.setupLink.expiresAt)}</Ltr>
                  </>
                )}
              </>
            ) : (
              '—'
            )}
          </Line>
        )}
      </Stack>

      <Group gap="sm">
        {a.setupPending && (a.role === 'DOCTOR' || a.role === 'ADMIN') && (
          <Button
            variant="light"
            size="sm"
            loading={resend.isPending}
            leftSection={resend.isSuccess ? <IconCheck size={16} aria-hidden /> : undefined}
            onClick={() => resend.mutate(undefined, { onSuccess: () => onDone(t('users.resent')) })}
          >
            {t('users.resend')}
          </Button>
        )}
        {a.status === 'ACTIVE' ? (
          <Button color="red" variant="light" size="sm" disabled={self} title={self ? t('users.notSelf') : undefined} onClick={() => setConfirm('suspend')}>
            {t('users.suspend')}
          </Button>
        ) : (
          <Button variant="light" size="sm" onClick={() => setConfirm('reactivate')}>
            {t('users.reactivate')}
          </Button>
        )}
      </Group>
      {self && a.status === 'ACTIVE' && (
        <Text size="xs" c="dimmed">
          {t('users.notSelf')}
        </Text>
      )}
      {resend.error ? <ErrorNotice error={resend.error} /> : null}

      {a.role === 'DOCTOR' && (
        <>
          <Divider />
          <DoctorPart account={a} onDone={onDone} />
        </>
      )}

      <ConfirmSheet
        opened={confirm !== null}
        onClose={() => {
          setConfirm(null);
          action.reset();
        }}
        title={confirm === 'suspend' ? t('users.suspendTitle') : t('users.reactivateTitle')}
        context={confirm === 'suspend' ? (a.role === 'DOCTOR' ? t('users.suspendDoctorBody') : t('users.suspendBody')) : t('users.reactivateBody')}
        confirmLabel={confirm === 'suspend' ? t('users.suspend') : t('users.reactivate')}
        keepLabel={t('users.keep')}
        pending={action.isPending}
        error={action.error}
        reason={{ label: t('users.reason'), helper: confirm === 'suspend' ? t('users.suspendReasonHelp') : t('users.reasonHelp'), maxLength: REASON_MAX }}
        onConfirm={(reason) =>
          action.mutate(reason ?? '', {
            onSuccess: () => {
              const message = confirm === 'suspend' ? t('users.suspended') : t('users.reactivated');
              setConfirm(null);
              onDone(message);
            },
          })
        }
      />
    </Stack>
  );
}

/** ADM-04's drawer: the account (EP-155) and, for a doctor, the practice part. End side wide, bottom sheet on a phone. */
export function AccountDrawer({ id, onClose, onDone }: { id: number | null; onClose: () => void; onDone: (message: string) => void }) {
  const { t, i18n } = useTranslation('admin');
  const wide = useIsWide();
  // The end side: right in left-to-right, left in Arabic.
  const end = i18n.dir() === 'rtl' ? 'left' : 'right';
  return (
    <Drawer
      opened={id !== null}
      onClose={onClose}
      position={wide ? end : 'bottom'}
      size={wide ? 'md' : 'auto'}
      title={t('users.drawerTitle')}
    >
      {id !== null && <AccountBody key={id} id={id} onDone={onDone} />}
    </Drawer>
  );
}
