// SHR-13: Simulated SMS panel — dev tool only.
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import {
  Container, Title, Table, Text, Badge, Stack, Paper, Alert, Button, Group,
} from '@mantine/core';
import { IconDeviceMobile, IconTrash } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';

interface SmsItem {
  id: number;
  phone: string;
  text: string;
  at: string;
}

export function SimulatedSmsPage() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ['dev-sms'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/dev/sms-messages', {});
      if (!response.ok) throw new Error('Failed to fetch SMS messages');
      return data;
    },
    refetchInterval: 3000,
  });

  const clearMutation = useMutation({
    mutationFn: async () => {
      const { response } = await api.DELETE('/api/v1/dev/sms-messages', {});
      if (!response.ok) throw new Error('Failed to delete messages');
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['dev-sms'] });
      refetch();
    },
  });

  const messages = (data?.items ?? []) as SmsItem[];

  return (
    <Container py="xl">
      <Stack gap="md">
        <Group justify="space-between" align="center">
          <Title order={2}>{t('smsPanel.title', { defaultValue: 'Simulated SMS Panel' })}</Title>
          {messages.length > 0 && (
            <Button
              variant="light"
              color="red"
              leftSection={<IconTrash size={16} />}
              onClick={() => clearMutation.mutate()}
              loading={clearMutation.isPending}
            >
              Clear messages
            </Button>
          )}
        </Group>

        <Alert color="orange" icon={<IconDeviceMobile size={16} />}>
          Developer tool — simulated SMS gateway messages.
        </Alert>

        {isLoading && <Text c="dimmed">{t('status.loading', { defaultValue: 'Loading...' })}</Text>}
        {isError && <Text c="red">{t('status.error', { defaultValue: 'Error loading messages' })}</Text>}
        {!isLoading && messages.length === 0 && (
          <Text c="dimmed">{t('smsPanel.empty', { defaultValue: 'No SMS messages yet.' })}</Text>
        )}

        {messages.length > 0 && (
          <Paper withBorder>
            <Table>
              <Table.Thead>
                <Table.Tr>
                  <Table.Th>{t('smsPanel.phone', { defaultValue: 'Phone' })}</Table.Th>
                  <Table.Th>{t('smsPanel.message', { defaultValue: 'Message' })}</Table.Th>
                  <Table.Th>{t('smsPanel.sentAt', { defaultValue: 'Sent at' })}</Table.Th>
                </Table.Tr>
              </Table.Thead>
              <Table.Tbody>
                {messages.map((m) => (
                  <Table.Tr key={m.id}>
                    <Table.Td>
                      <Badge variant="light" color="teal">{m.phone}</Badge>
                    </Table.Td>
                    <Table.Td>
                      <Text size="sm" style={{ fontFamily: 'monospace' }}>{m.text}</Text>
                    </Table.Td>
                    <Table.Td>
                      <Text size="sm" c="dimmed">
                        {m.at ? new Date(m.at).toLocaleString() : ''}
                      </Text>
                    </Table.Td>
                  </Table.Tr>
                ))}
              </Table.Tbody>
            </Table>
          </Paper>
        )}
      </Stack>
    </Container>
  );
}
