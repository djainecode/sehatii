import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useTranslation } from 'react-i18next';
import { Alert, Text, List } from '@mantine/core';
import { IconAlertCircle } from '@tabler/icons-react';
/**
 * CMP-11 — maps an error body (code + field errors) to translated messages.
 * Shows a top-level alert for the error code and can supply per-field messages.
 *
 * Usage: render <FormErrorFieldSet error={...} /> in a form.
 * For field-level errors, use `useFormErrors` hook to bind them to Mantine form.
 */
export function FormErrorFieldSet({ error }) {
    const { t } = useTranslation('errors');
    if (!error)
        return null;
    const globalMessage = t(error.code, { defaultValue: t('INTERNAL_ERROR') });
    return (_jsx(Alert, { icon: _jsx(IconAlertCircle, { size: 16 }), color: "red", title: globalMessage, variant: "light", children: error.fieldErrors && error.fieldErrors.length > 0 && (_jsx(List, { size: "sm", mt: 4, children: error.fieldErrors.map((fe, i) => (_jsxs(List.Item, { children: [_jsx(Text, { span: true, fw: 500, children: t(`field.${fe.field}`, { defaultValue: fe.field }) }), ': ', t(fe.code, { defaultValue: fe.code })] }, i))) })) }));
}
/** Extracts Mantine form-compatible field errors from an API error body */
export function extractFieldErrors(error) {
    if (!error?.fieldErrors)
        return {};
    const result = {};
    for (const fe of error.fieldErrors) {
        result[fe.field] = fe.code;
    }
    return result;
}
