import { useTranslation } from 'react-i18next';
import { Container, Title, Text, Button, Center, Stack } from '@mantine/core';
import { IconServerOff } from '@tabler/icons-react';

export function ServerErrorPage() {
  const { t } = useTranslation();
  return (
    <Container py="xl">
      <Center>
        <Stack align="center" gap="md">
          <IconServerOff size={80} color="var(--mantine-color-red-6)" />
          <Title order={1}>{t('serverError.title')}</Title>
          <Text c="dimmed" ta="center">{t('serverError.message')}</Text>
          <Button onClick={() => window.location.reload()}>{t('actions.retry')}</Button>
        </Stack>
      </Center>
    </Container>
  );
}
