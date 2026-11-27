import type { ReactNode } from 'react';
import { Alert, Button, Drawer, Group, Modal, Stack, Text, Textarea } from '@mantine/core';
import { IconAlertTriangle } from '@tabler/icons-react';
import { useState } from 'react';
import { useIsWide } from '../lib/useIsWide';
import { ErrorNotice } from './ErrorNotice';

type Props = {
  opened: boolean;
  onClose: () => void;
  title: string;
  /** Context lines: date, time, doctor. */
  context?: ReactNode;
  /** The late-cancellation notice, naming the window in force. */
  lateNotice?: string;
  confirmLabel: string;
  keepLabel: string;
  pending?: boolean;
  /** A server refusal shows inside the dialog. */
  error?: unknown;
  onConfirm: (reason?: string) => void;
  /** Variant with a required reason (doctor, admin). */
  reason?: { label: string; helper: string; maxLength: number };
};

/** CMP-07: phone bottom sheet, wide centred modal. Focus trap and Esc come from Mantine. */
export function ConfirmSheet(p: Props) {
  const wide = useIsWide();
  const [reasonText, setReasonText] = useState('');

  const body = (
    <Stack gap="md">
      {p.lateNotice && (
        <Alert color="yellow" icon={<IconAlertTriangle aria-hidden />}>
          {p.lateNotice}
        </Alert>
      )}
      {p.context && <Text>{p.context}</Text>}
      {p.reason && (
        <Textarea
          label={p.reason.label}
          description={p.reason.helper}
          required
          maxLength={p.reason.maxLength}
          value={reasonText}
          onChange={(e) => setReasonText(e.currentTarget.value)}
          rightSectionProps={{ style: { alignItems: 'flex-end' } }}
          autosize
          minRows={3}
        />
      )}
      {p.error !== undefined && p.error !== null && <ErrorNotice error={p.error} />}
      {/* The primary button is last, so in Arabic it ends up on the left. */}
      <Group justify="flex-end" gap="sm">
        <Button variant="default" onClick={p.onClose} disabled={p.pending} style={{ minHeight: 'var(--touch-target)' }}>
          {p.keepLabel}
        </Button>
        <Button
          color="red"
          loading={p.pending}
          disabled={p.pending || (!!p.reason && reasonText.trim().length === 0)}
          onClick={() => p.onConfirm(p.reason ? reasonText.trim() : undefined)}
          style={{ minHeight: 'var(--touch-target)' }}
        >
          {p.confirmLabel}
        </Button>
      </Group>
    </Stack>
  );

  if (wide) {
    return (
      <Modal opened={p.opened} onClose={p.onClose} title={p.title} centered closeOnClickOutside={!p.pending}>
        {body}
      </Modal>
    );
  }
  return (
    <Drawer opened={p.opened} onClose={p.onClose} title={p.title} position="bottom" closeOnClickOutside={!p.pending}>
      {body}
    </Drawer>
  );
}
