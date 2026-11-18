import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Container, Title, Text, Button, Center, Stack } from '@mantine/core';
import { IconError404 } from '@tabler/icons-react';

export function NotFoundPage() {
  const { t } = useTranslation();
  return (
    <Container py="xl">
      <Center>
        <Stack align="center" gap="md">
          <IconError404 size={80} color="var(--mantine-color-teal-6)" />
          <Title order={1}>{t('notFound.title')}</Title>
          <Text c="dimmed" ta="center">{t('notFound.message')}</Text>
          <Button component={Link} to="/">{t('notFound.action')}</Button>
        </Stack>
      </Center>
    </Container>
  );
}
