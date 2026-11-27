import { Alert, Button, Group, Stack, Text } from '@mantine/core';
import { IconAlertCircle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { errorMessage, requestIdOf } from '../lib/errorMessage';
import { Ltr } from './Ltr';

type Props = { error: unknown; onRetry?: () => void; title?: string };

/** An error shown from its code, with the request id and a Retry. */
export function ErrorNotice({ error, onRetry, title }: Props) {
  const { t } = useTranslation('shared');
  const id = requestIdOf(error);
  return (
    <Alert color="red" icon={<IconAlertCircle aria-hidden />} title={title} role="alert">
      <Stack gap="xs">
        <Text size="sm">{errorMessage(error)}</Text>
        {id && (
          <Text size="xs" c="dimmed">
            {t('requestId', { id: '' })}
            <Ltr>{id}</Ltr>
          </Text>
        )}
        {onRetry && (
          <Group>
            <Button size="xs" variant="light" onClick={onRetry}>
              {t('actions.retry')}
            </Button>
          </Group>
        )}
      </Stack>
    </Alert>
  );
}
