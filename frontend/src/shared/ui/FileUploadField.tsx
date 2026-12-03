import { useRef, useState } from 'react';
import { Button, FileButton, Group, Input, Stack, Text } from '@mantine/core';
import { IconAlertTriangle, IconFile, IconPhoto } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { Ltr } from './Ltr';

export const DOCUMENT_TYPES = ['application/pdf', 'image/jpeg', 'image/png'];
export const IMAGE_TYPES = ['image/jpeg', 'image/png', 'image/webp'];
export const DOCUMENT_MAX_BYTES = 5 * 1024 * 1024;
export const IMAGE_MAX_BYTES = 2 * 1024 * 1024;

/** "1.2 MB", always with Latin digits. */
export function formatBytes(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

type Props = {
  label: string;
  variant: 'doc' | 'image';
  value: File | null;
  onChange: (file: File | null) => void;
  /** A server error for this field (from CMP-11), already translated. */
  error?: string | null;
  required?: boolean;
  /** The image variant shows the current file by name when the value comes from the server. */
  currentName?: string | null;
  /** True while the form is sending: a spinner in the button, no percentage (correction CN-5, RV-20). */
  uploading?: boolean;
  disabled?: boolean;
};

/**
 * CMP-D4: one file only. Type and size are checked on the client before sending; the server checks again by content.
 * A failed submit keeps the chosen file (the form keeps the value). The button opens the file dialog (keyboard friendly).
 */
export function FileUploadField({ label, variant, value, onChange, error, required, currentName, uploading, disabled }: Props) {
  const { t } = useTranslation('practiceUi');
  const resetRef = useRef<() => void>(null);
  const [clientError, setClientError] = useState<string | null>(null);
  const types = variant === 'doc' ? DOCUMENT_TYPES : IMAGE_TYPES;
  const maxBytes = variant === 'doc' ? DOCUMENT_MAX_BYTES : IMAGE_MAX_BYTES;
  const [rejected, setRejected] = useState<string | null>(null);

  const pick = (file: File | null) => {
    resetRef.current?.();
    if (!file) return;
    if (!types.includes(file.type)) {
      setRejected(file.name);
      setClientError(t(variant === 'doc' ? 'file.typeDoc' : 'file.typeImage'));
      return;
    }
    if (file.size > maxBytes) {
      setRejected(file.name);
      setClientError(t(variant === 'doc' ? 'file.tooLargeDoc' : 'file.tooLargeImage'));
      return;
    }
    setRejected(null);
    setClientError(null);
    onChange(file);
  };

  const shownError = clientError ?? error ?? null;
  const name = value?.name ?? currentName ?? null;
  const icon = variant === 'doc' ? <IconFile size={18} aria-hidden /> : <IconPhoto size={18} aria-hidden />;

  return (
    <Input.Wrapper
      label={label}
      required={required}
      description={t(variant === 'doc' ? 'file.helperDoc' : 'file.helperImage')}
      error={shownError}
      inputWrapperOrder={['label', 'input', 'description', 'error']}
    >
      <Stack gap="xs" mt={4}>
        {name && (
          <Group gap="xs" wrap="nowrap">
            {icon}
            <Text size="sm" style={{ overflowWrap: 'anywhere' }}>
              <Ltr>{name}</Ltr>
            </Text>
            {value && (
              <Text size="xs" c="dimmed">
                <Ltr>{formatBytes(value.size)}</Ltr>
              </Text>
            )}
          </Group>
        )}
        {rejected && (
          <Group gap="xs" wrap="nowrap" c="red">
            <IconAlertTriangle size={16} aria-hidden />
            <Text size="sm">
              <Ltr>{rejected}</Ltr>
            </Text>
          </Group>
        )}
        <Group gap="sm">
          <FileButton resetRef={resetRef} onChange={pick} accept={types.join(',')} disabled={disabled || uploading}>
            {(props) => (
              <Button {...props} variant="default" loading={uploading} style={{ minHeight: 'var(--touch-target)' }}>
                {name ? t('file.replace') : t('file.choose')}
              </Button>
            )}
          </FileButton>
          {name && (
            <Button
              variant="subtle"
              color="red"
              disabled={disabled || uploading}
              onClick={() => {
                setRejected(null);
                setClientError(null);
                onChange(null);
              }}
              style={{ minHeight: 'var(--touch-target)' }}
            >
              {t('file.remove')}
            </Button>
          )}
        </Group>
      </Stack>
    </Input.Wrapper>
  );
}
