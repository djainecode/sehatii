import type { UseFormReturnType } from '@mantine/form';
import i18n from 'i18next';
import { ApiError } from '../api/errors';

/**
 * Maps an error body's field errors onto a Mantine form's fields, translated by code (patient screens).
 * Returns true when at least one field error was placed on a field.
 */
export function applyFieldErrors<T extends Record<string, unknown>>(
  form: UseFormReturnType<T>,
  error: unknown,
  fieldMap: Record<string, keyof T & string> = {},
): boolean {
  if (!(error instanceof ApiError)) return false;
  let placed = false;
  for (const fe of error.fieldErrors) {
    const name = (fieldMap[fe.field] ?? fe.field) as keyof T & string;
    if (name in form.values) {
      const key = `fieldErrors.${fe.code}`;
      form.setFieldError(name, i18n.exists(key, { ns: 'shared' }) ? i18n.t(key, { ns: 'shared' }) : i18n.t('fieldErrors.unknown', { ns: 'shared' }));
      placed = true;
    }
  }
  return placed;
}
