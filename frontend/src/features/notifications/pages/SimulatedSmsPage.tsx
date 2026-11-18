// SHR-13: Simulated SMS panel — dev tool only.
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import {
  Container, Title, Table, Text, Badge, Stack, Paper, Alert,
} from '@mantine/core';
import { IconDeviceMobile } from '@tabler/icons-react';
import { api } from '../../../shared/api/client';

interface SmsItem {
  id: number;
  phone: string;
  text: string;
  at: string;
}

export function SimulatedSmsPage() {
  const { t } = useTranslation();
  const { data, isLoading, isError } = useQuery({
    queryKey: ['dev-sms'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/dev/sms-messages', {});
      if (!response.ok) throw new Error('Failed');
      return data;
    },
    refetchInterval: 5000,
  });

  const messages = (data?.items ?? []) as SmsItem[];

  return (
    <Container py="xl">
      <Stack gap="md">
        <Title order={2}>{t('smsPanel.title')}</Title>
        <Alert color="orange" icon={<IconDeviceMobile size={16} />}>
          Developer tool — simulated SMS gateway messages.
        </Alert>
        {isLoading && <Text c="dimmed">{t('status.loading')}</Text>}
        {isError && <Text c="red">{t('status.error')}</Text>}
        {!isLoading && messages.length === 0 && (
          <Text c="dimmed">{t('smsPanel.empty')}</Text>
        )}
        {messages.length > 0 && (
          <Paper withBorder>
            <Table>
              <Table.Thead>
                <Table.Tr>
                  <Table.Th>{t('smsPanel.phone')}</Table.Th>
                  <Table.Th>{t('smsPanel.message')}</Table.Th>
                  <Table.Th>{t('smsPanel.sentAt')}</Table.Th>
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
