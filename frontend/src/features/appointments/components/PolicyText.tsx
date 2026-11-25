import { Stack, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';

/** W-19: the cancellation and modification policy in plain words, built from the two effective values. */
export function PolicyText({ windowHours, modificationPolicy }: { windowHours: number; modificationPolicy: 'FREE' | 'LOCKED' }) {
  const { t } = useTranslation('shared');
  return (
    <Stack gap={4}>
      <Text size="sm">{t('appointments:policy.cancel', { n: windowHours })}</Text>
      <Text size="sm">
        {modificationPolicy === 'FREE' ? t('appointments:policy.rescheduleFree', { n: windowHours }) : t('appointments:policy.rescheduleLocked')}
      </Text>
    </Stack>
  );
}
