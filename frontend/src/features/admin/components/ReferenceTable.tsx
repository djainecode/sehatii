import { useMemo, useState } from 'react';
import {
  Badge,
  Button,
  Card,
  Group,
  Modal,
  NumberInput,
  Select,
  Skeleton,
  Stack,
  Switch,
  Table,
  TagsInput,
  Text,
  TextInput,
} from '@mantine/core';
import { IconPencil, IconPlus, IconSearch } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import {
  useCreateReferenceEntry,
  useReferenceEntries,
  useSetReferenceActive,
  useUpdateReferenceEntry,
  type ReferenceEntry,
  type ReferenceKind,
} from '../api/reference';
import { ApiError } from '../../../shared/api/errors';
import { EmptyState } from '../../../shared/ui/EmptyState';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { Ltr } from '../../../shared/ui/Ltr';
import { useIsWide } from '../../../shared/lib/useIsWide';

type Lang = 'en' | 'ar' | 'fr';
const LANGS: Lang[] = ['en', 'ar', 'fr'];

/** What each kind carries (EP-036 to EP-041, S4-53). */
export const KIND_SHAPE: Record<ReferenceKind, { parent: ReferenceKind | null; synonyms: boolean; centre: boolean; codeHint: string }> = {
  wilayas: { parent: null, synonyms: false, centre: true, codeHint: '16' },
  communes: { parent: 'wilayas', synonyms: false, centre: true, codeHint: '1601' },
  specialties: { parent: null, synonyms: true, centre: false, codeHint: 'CARDIOLOGY' },
  languages: { parent: null, synonyms: false, centre: false, codeHint: 'ar' },
  services: { parent: 'specialties', synonyms: true, centre: false, codeHint: 'SCALING' },
};

type FormValues = {
  code: string;
  labels: Record<Lang, string>;
  synonyms: Record<Lang, string[]>;
  lat: number | '';
  lng: number | '';
  parentCode: string | null;
};

const valuesOf = (e: ReferenceEntry | null, parentCode: string | null): FormValues => ({
  code: e?.code ?? '',
  labels: { en: e?.labels.en ?? '', ar: e?.labels.ar ?? '', fr: e?.labels.fr ?? '' },
  synonyms: { en: e?.synonyms?.en ?? [], ar: e?.synonyms?.ar ?? [], fr: e?.synonyms?.fr ?? [] },
  lat: e?.centre?.lat ?? '',
  lng: e?.centre?.lng ?? '',
  parentCode: e?.parentCode ?? parentCode,
});

/** The label in the interface language, English when the translation is missing (FR-REF-02). */
export function labelOf(e: ReferenceEntry, lang: string): string {
  const key = lang.slice(0, 2);
  if (key === 'ar' || key === 'fr') return e.labels[key] || e.labels.en;
  return e.labels.en;
}

/** One entry: create (with its code, fixed afterwards) or edit labels, synonyms and the centre. */
function EntryModal({
  kind,
  entry,
  parentCode,
  parents,
  opened,
  onClose,
  onSaved,
}: {
  kind: ReferenceKind;
  entry: ReferenceEntry | null;
  parentCode: string | null;
  parents: { value: string; label: string }[];
  opened: boolean;
  onClose: () => void;
  onSaved: (message: string) => void;
}) {
  const { t } = useTranslation('admin');
  const { t: tc } = useTranslation();
  const shape = KIND_SHAPE[kind];
  const create = useCreateReferenceEntry(kind);
  const update = useUpdateReferenceEntry(kind);
  const save = entry ? update : create;
  const [v, setV] = useState<FormValues>(() => valuesOf(entry, parentCode));
  const [centreError, setCentreError] = useState<string | null>(null);

  const e = save.error instanceof ApiError ? save.error : null;
  const fe = (field: string) => {
    if (!e) return undefined;
    if (field === 'code' && e.code === 'CODE_TAKEN') return t('reference.codeTaken');
    const f = e.fieldErrors.find((x) => x.field === field || x.field.startsWith(`${field}.`));
    if (!f) return undefined;
    if (f.code === 'CODE_TAKEN') return t('reference.codeTaken');
    return tc(`fieldErrors.${f.code}`, { defaultValue: tc('fieldErrors.unknown') });
  };
  const placed =
    !!e && (e.code === 'CODE_TAKEN' || e.fieldErrors.some((f) => ['code', 'labels', 'synonyms', 'centre', 'parentCode'].some((k) => f.field === k || f.field.startsWith(`${k}.`))));

  const submit = () => {
    const both = v.lat !== '' && v.lng !== '';
    const none = v.lat === '' && v.lng === '';
    if (shape.centre && !both && !none) {
      setCentreError(t('reference.centreBoth'));
      return;
    }
    setCentreError(null);
    const labels = { en: v.labels.en.trim(), ar: v.labels.ar.trim() || null, fr: v.labels.fr.trim() || null };
    const synonyms = shape.synonyms ? { en: v.synonyms.en, ar: v.synonyms.ar, fr: v.synonyms.fr } : null;
    const centre = shape.centre && both ? { lat: Number(v.lat), lng: Number(v.lng) } : null;
    const done = () => onSaved(entry ? t('reference.saved') : t('reference.added'));
    if (entry) {
      update.mutate({ code: entry.code, body: { labels, synonyms, centre } }, { onSuccess: done });
    } else {
      create.mutate({ code: v.code.trim(), labels, parentCode: shape.parent ? v.parentCode : null, synonyms, centre }, { onSuccess: done });
    }
  };

  return (
    <Modal opened={opened} onClose={onClose} title={entry ? t('reference.editTitle') : t('reference.addTitle')} centered size="lg" closeOnClickOutside={!save.isPending}>
      <Stack gap="sm">
        <TextInput
          label={t('reference.code')}
          description={entry ? t('reference.codeFixed') : t('reference.codeHelp', { example: shape.codeHint })}
          inputWrapperOrder={['label', 'input', 'description', 'error']}
          required
          dir="ltr"
          maxLength={40}
          disabled={!!entry}
          value={v.code}
          onChange={(ev) => setV({ ...v, code: ev.currentTarget.value })}
          error={fe('code')}
        />
        {shape.parent && (
          <Select
            label={t(`reference.parent.${shape.parent}`)}
            required
            searchable
            disabled={!!entry}
            data={parents}
            value={v.parentCode}
            onChange={(x) => setV({ ...v, parentCode: x })}
            error={fe('parentCode')}
          />
        )}
        {LANGS.map((l) => (
          <TextInput
            key={l}
            label={t(`reference.label.${l}`)}
            required={l === 'en'}
            description={l === 'en' ? undefined : t('reference.labelFallback')}
            maxLength={100}
            dir={l === 'ar' ? 'rtl' : 'ltr'}
            lang={l}
            value={v.labels[l]}
            onChange={(ev) => setV({ ...v, labels: { ...v.labels, [l]: ev.currentTarget.value } })}
            error={fe(`labels.${l}`)}
          />
        ))}
        {shape.synonyms &&
          LANGS.map((l) => (
            <TagsInput
              key={l}
              label={t(`reference.synonyms.${l}`)}
              description={l === 'en' ? t('reference.synonymsHelp') : undefined}
              maxTags={20}
              dir={l === 'ar' ? 'rtl' : 'ltr'}
              lang={l}
              splitChars={[',', '|']}
              value={v.synonyms[l]}
              onChange={(x) => setV({ ...v, synonyms: { ...v.synonyms, [l]: x.map((s) => s.slice(0, 50)) } })}
              error={fe(`synonyms.${l}`)}
            />
          ))}
        {shape.centre && (
          <Group grow align="flex-start">
            <NumberInput
              label={t('reference.lat')}
              dir="ltr"
              min={18}
              max={38}
              decimalScale={6}
              value={v.lat}
              onChange={(x) => setV({ ...v, lat: x === '' ? '' : Number(x) })}
              error={centreError ?? fe('centre')}
            />
            <NumberInput
              label={t('reference.lng')}
              dir="ltr"
              min={-9}
              max={12}
              decimalScale={6}
              value={v.lng}
              onChange={(x) => setV({ ...v, lng: x === '' ? '' : Number(x) })}
            />
          </Group>
        )}
        {save.error && !placed ? <ErrorNotice error={save.error} /> : null}
        <Group justify="flex-end" gap="sm">
          <Button variant="default" onClick={onClose} disabled={save.isPending}>
            {tc('actions.cancel')}
          </Button>
          <Button
            onClick={submit}
            loading={save.isPending}
            disabled={!v.code.trim() || !v.labels.en.trim() || (!!shape.parent && !entry && !v.parentCode)}
          >
            {entry ? t('reference.save') : t('reference.add')}
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}

type Props = {
  kind: ReferenceKind;
  /** Communes of a wilaya, services of a specialty. */
  parentCode?: string | null;
  /** The parent kind's entries, for the create form's picker. */
  parents?: { value: string; label: string }[];
  /** ADM-06: how many doctors selected each service. */
  showUsage?: boolean;
  onDone: (message: string) => void;
};

/** One kind's entries: a client-side filter, add, edit, and the active switch (never deleted, FR-REF-03). */
export function ReferenceTable({ kind, parentCode = null, parents = [], showUsage, onDone }: Props) {
  const { t, i18n } = useTranslation('admin');
  const wide = useIsWide();
  const shape = KIND_SHAPE[kind];
  const needsParent = !!shape.parent;
  const q = useReferenceEntries(kind, parentCode, !needsParent || !!parentCode);
  const setActive = useSetReferenceActive(kind);
  const [filter, setFilter] = useState('');
  const [editing, setEditing] = useState<ReferenceEntry | 'new' | null>(null);
  const [toggling, setToggling] = useState<string | null>(null);

  const items = useMemo(() => {
    const term = filter.trim().toLowerCase();
    const all = q.data?.items ?? [];
    if (!term) return all;
    return all.filter(
      (e) =>
        e.code.toLowerCase().includes(term) ||
        [e.labels.en, e.labels.ar, e.labels.fr].some((l) => l?.toLowerCase().includes(term)) ||
        (e.synonyms && [...e.synonyms.en, ...e.synonyms.ar, ...e.synonyms.fr].some((s) => s.toLowerCase().includes(term))),
    );
  }, [q.data, filter]);

  const toggle = (e: ReferenceEntry) => {
    setToggling(e.code);
    setActive.mutate(
      { code: e.code, active: !e.active },
      {
        onSuccess: (r) => onDone(r.active ? t('reference.reactivated', { label: labelOf(r, i18n.language) }) : t('reference.deactivated', { label: labelOf(r, i18n.language) })),
        onSettled: () => setToggling(null),
      },
    );
  };

  const activeSwitch = (e: ReferenceEntry) => (
    <Switch
      checked={e.active}
      onChange={() => toggle(e)}
      disabled={toggling === e.code}
      label={e.active ? t('reference.active') : t('reference.inactive')}
      aria-label={t('reference.toggle', { label: labelOf(e, i18n.language) })}
    />
  );
  const editButton = (e: ReferenceEntry) => (
    <Button variant="subtle" size="xs" leftSection={<IconPencil size={14} aria-hidden />} onClick={() => setEditing(e)}>
      {t('reference.edit')}
    </Button>
  );
  const synonymsOf = (e: ReferenceEntry) => (e.synonyms ? [...e.synonyms.en, ...e.synonyms.fr, ...e.synonyms.ar].join(', ') : '');

  let body;
  if (needsParent && !parentCode) {
    body = <EmptyState title={t(`reference.pickParent.${shape.parent}`)} />;
  } else if (q.isLoading) {
    body = (
      <Stack gap="xs" aria-busy="true" aria-label={t('loading')}>
        {[0, 1, 2, 3].map((i) => (
          <Skeleton key={i} height={40} />
        ))}
      </Stack>
    );
  } else if (q.error) {
    body = <ErrorNotice error={q.error} onRetry={() => void q.refetch()} />;
  } else if (items.length === 0) {
    body = <EmptyState title={filter ? t('reference.noMatch') : t('reference.empty')} />;
  } else if (wide) {
    body = (
      <Table.ScrollContainer minWidth={720}>
        <Table striped highlightOnHover verticalSpacing="xs">
          <Table.Thead>
            <Table.Tr>
              <Table.Th>{t('reference.code')}</Table.Th>
              <Table.Th>{t('reference.label.en')}</Table.Th>
              <Table.Th>{t('reference.label.fr')}</Table.Th>
              <Table.Th>{t('reference.label.ar')}</Table.Th>
              {shape.synonyms && <Table.Th>{t('reference.synonymsCol')}</Table.Th>}
              {showUsage && <Table.Th ta="end">{t('reference.usedBy')}</Table.Th>}
              <Table.Th>{t('reference.state')}</Table.Th>
              <Table.Th />
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {items.map((e) => (
              <Table.Tr key={e.code} c={e.active ? undefined : 'dimmed'}>
                <Table.Td>
                  <Ltr>{e.code}</Ltr>
                </Table.Td>
                <Table.Td lang="en" dir="ltr">
                  {e.labels.en}
                </Table.Td>
                <Table.Td lang="fr" dir="ltr">
                  {e.labels.fr ?? <Text span c="dimmed" size="sm">{t('reference.fallsBack')}</Text>}
                </Table.Td>
                <Table.Td lang="ar" dir="rtl">
                  {e.labels.ar ?? <Text span c="dimmed" size="sm">{t('reference.fallsBack')}</Text>}
                </Table.Td>
                {shape.synonyms && (
                  <Table.Td maw={240}>
                    <Text size="sm" truncate title={synonymsOf(e)}>
                      {synonymsOf(e) || '—'}
                    </Text>
                  </Table.Td>
                )}
                {showUsage && (
                  <Table.Td ta="end">
                    <Ltr>{e.usedBy ?? 0}</Ltr>
                  </Table.Td>
                )}
                <Table.Td>{activeSwitch(e)}</Table.Td>
                <Table.Td>{editButton(e)}</Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </Table.ScrollContainer>
    );
  } else {
    body = (
      <Stack gap="xs">
        {items.map((e) => (
          <Card key={e.code} withBorder padding="sm">
            <Stack gap={4}>
              <Group justify="space-between" wrap="nowrap">
                <Text fw={600} c={e.active ? undefined : 'dimmed'}>
                  {labelOf(e, i18n.language)}
                </Text>
                <Badge variant="default">
                  <Ltr>{e.code}</Ltr>
                </Badge>
              </Group>
              {showUsage && (
                <Text size="sm" c="dimmed">
                  {t('reference.usedByCount', { count: e.usedBy ?? 0 })}
                </Text>
              )}
              <Group justify="space-between">
                {activeSwitch(e)}
                {editButton(e)}
              </Group>
            </Stack>
          </Card>
        ))}
      </Stack>
    );
  }

  return (
    <Stack gap="sm">
      <Group justify="space-between" align="flex-end" wrap="wrap" gap="sm">
        <TextInput
          label={t('reference.filter')}
          leftSection={<IconSearch size={16} aria-hidden />}
          value={filter}
          onChange={(e) => setFilter(e.currentTarget.value)}
          style={{ flex: '1 1 240px', maxWidth: 360 }}
          disabled={needsParent && !parentCode}
        />
        <Button leftSection={<IconPlus size={16} aria-hidden />} onClick={() => setEditing('new')} disabled={needsParent && !parentCode}>
          {t(`reference.addKind.${kind}`)}
        </Button>
      </Group>
      {q.data && (
        <Text size="xs" c="dimmed">
          {t('reference.count', { count: q.data.items.length, active: q.data.items.filter((e) => e.active).length })}
        </Text>
      )}
      {setActive.error ? <ErrorNotice error={setActive.error} /> : null}
      {body}
      {editing && (
        <EntryModal
          key={editing === 'new' ? 'new' : editing.code}
          kind={kind}
          entry={editing === 'new' ? null : editing}
          parentCode={parentCode}
          parents={parents}
          opened
          onClose={() => setEditing(null)}
          onSaved={(m) => {
            setEditing(null);
            onDone(m);
          }}
        />
      )}
    </Stack>
  );
}
