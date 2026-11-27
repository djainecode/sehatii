import { useTranslation } from 'react-i18next';
import { Alert, Text, List } from '@mantine/core';
import { IconAlertCircle } from '@tabler/icons-react';
import type { ApiError, FieldError } from '../../api/errors';

export type { ApiError, FieldError };

interface Props {
  error: ApiError | null;
  /** Call this to get the translated error message for a field */
  getFieldError?: (field: string) => string | undefined;
}

/**
 * CMP-11 — maps an error body (code + field errors) to translated messages.
 * Shows a top-level alert for the error code and can supply per-field messages.
 *
 * Usage: render <FormErrorFieldSet error={...} /> in a form.
 * For field-level errors, use `useFormErrors` hook to bind them to Mantine form.
 */
export function FormErrorFieldSet({ error }: Props) {
  const { t } = useTranslation('errors');

  if (!error) return null;

  const globalMessage = t(error.code as Parameters<typeof t>[0], {
    ...(error.params ?? {}),
    requestId: error.requestId,
    defaultValue: t('INTERNAL_ERROR', { requestId: error.requestId }),
  });

  return (
    <Alert
      icon={<IconAlertCircle size={16} />}
      color="red"
      title={globalMessage}
      variant="light"
    >
      {error.fieldErrors && error.fieldErrors.length > 0 && (
        <List size="sm" mt={4}>
          {error.fieldErrors.map((fe, i) => (
            <List.Item key={i}>
              <Text span fw={500}>{t(`field.${fe.field}` as Parameters<typeof t>[0], { defaultValue: fe.field })}</Text>
              {': '}
              {t(fe.code as Parameters<typeof t>[0], { ...(fe.params ?? {}), defaultValue: fe.code })}
            </List.Item>
          ))}
        </List>
      )}
    </Alert>
  );
}

/** Extracts Mantine form-compatible field errors from an API error body */
export function extractFieldErrors(error: ApiError | null): Record<string, string> {
  if (!error?.fieldErrors) return {};
  const result: Record<string, string> = {};
  for (const fe of error.fieldErrors) {
    result[fe.field] = fe.code;
  }
  return result;
}
