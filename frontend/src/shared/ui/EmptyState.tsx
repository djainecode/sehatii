import type { ReactNode } from 'react';
import { Stack, Text, Title } from '@mantine/core';

export function EmptyState({ title, body, action }: { title: string; body?: string; action?: ReactNode }) {
  return (
    <Stack align="center" gap="xs" py="xl" ta="center">
      <Title order={3} fz="lg">
        {title}
      </Title>
      {body && <Text c="dimmed">{body}</Text>}
      {action}
    </Stack>
  );
}
