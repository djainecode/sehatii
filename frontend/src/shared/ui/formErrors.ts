import type { UseFormReturnType } from '@mantine/form';
import type { TFunction } from 'i18next';
import { ApiError } from '../api/errors';

/**
 * CMP-11 stand-in (the lead owns the final version): maps an error body's field errors onto the form's
 * fields, translated by code. Returns true when at least one field error was placed on a field.
 */
export function applyFieldErrors<T extends Record<string, unknown>>(
  form: UseFormReturnType<T>,
  error: unknown,
  t: TFunction,
  fieldMap: Record<string, keyof T & string> = {},
): boolean {
  if (!(error instanceof ApiError)) return false;
  let placed = false;
  for (const fe of error.fieldErrors) {
    const name = (fieldMap[fe.field] ?? fe.field) as keyof T & string;
    if (name in form.values) {
      form.setFieldError(name, t(`fieldErrors.${fe.code}`, { defaultValue: t('fieldErrors.unknown') }));
      placed = true;
    }
  }
  return placed;
}
