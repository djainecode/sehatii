import { useRef, useState } from 'react';
import { Alert, Button, Card, FileButton, Group, Stack, Table, Text, Title } from '@mantine/core';
import { IconAlertTriangle, IconCheck, IconDownload, IconFileTypeCsv } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { downloadReferenceTemplate, useImportReferenceCsv, type ImportReport, type ReferenceKind } from '../api/reference';
import { ApiError } from '../../../shared/api/errors';
import { ErrorNotice } from '../../../shared/ui/ErrorNotice';
import { formatBytes } from '../../../shared/ui/FileUploadField';
import { Ltr } from '../../../shared/ui/Ltr';

const MAX_BYTES = 1024 * 1024;
/** Browsers name CSV files differently; the server checks the content again. */
const CSV_TYPES = ['text/csv', 'application/vnd.ms-excel', 'text/plain', ''];

/**
 * CMP-A3: the CSV import of one reference kind (EP-041, EP-042). Download the template, choose a file (UTF-8, at most
 * 1 MB), import. Rows are added or updated by code; the report lists the rejected rows by line. Nothing is deactivated.
 */
export function CsvImportPanel({ kind }: { kind: ReferenceKind }) {
  const { t } = useTranslation('admin');
  const importCsv = useImportReferenceCsv(kind);
  const reset = useRef<() => void>(null);
  const [file, setFile] = useState<File | null>(null);
  const [clientError, setClientError] = useState<string | null>(null);
  const [report, setReport] = useState<ImportReport | null>(null);
  const [templateError, setTemplateError] = useState<unknown>(null);
  const [downloading, setDownloading] = useState(false);

  const pick = (f: File | null) => {
    reset.current?.();
    setReport(null);
    importCsv.reset();
    if (!f) return;
    if (!f.name.toLowerCase().endsWith('.csv') || !CSV_TYPES.includes(f.type)) {
      setClientError(t('csv.typeError'));
      setFile(null);
      return;
    }
    if (f.size > MAX_BYTES) {
      setClientError(t('csv.sizeError'));
      setFile(null);
      return;
    }
    setClientError(null);
    setFile(f);
  };

  const run = () => {
    if (!file) return;
    importCsv.mutate(file, {
      onSuccess: (r) => {
        setReport(r);
        setFile(null);
      },
    });
  };

  const template = async () => {
    setTemplateError(null);
    setDownloading(true);
    try {
      await downloadReferenceTemplate(kind);
    } catch (e) {
      setTemplateError(e);
    } finally {
      setDownloading(false);
    }
  };

  const e = importCsv.error instanceof ApiError ? importCsv.error : null;
  const serverMessage =
    e?.code === 'CSV_INVALID'
      ? t('csv.invalid')
      : e?.code === 'FILE_TOO_LARGE' || e?.fieldErrors.some((f) => f.code === 'FILE_TOO_LARGE')
        ? t('csv.sizeError')
        : e?.code === 'FILE_TYPE_NOT_ALLOWED' || e?.fieldErrors.some((f) => f.code === 'FILE_TYPE_NOT_ALLOWED')
          ? t('csv.typeError')
          : null;

  return (
    <Card withBorder padding="md">
      <Stack gap="sm">
        <div>
          <Title order={3} fz="h5">
            {t('csv.title')}
          </Title>
          <Text size="sm" c="dimmed">
            {t('csv.help')}
          </Text>
        </div>
        <Group gap="sm" wrap="wrap">
          <Button variant="default" leftSection={<IconDownload size={16} aria-hidden />} onClick={() => void template()} loading={downloading}>
            {t('csv.template')}
          </Button>
          <FileButton resetRef={reset} onChange={pick} accept=".csv,text/csv">
            {(props) => (
              <Button {...props} variant="light" leftSection={<IconFileTypeCsv size={16} aria-hidden />}>
                {file ? t('csv.replace') : t('csv.choose')}
              </Button>
            )}
          </FileButton>
          <Button onClick={run} disabled={!file} loading={importCsv.isPending}>
            {t('csv.import')}
          </Button>
        </Group>
        {file && (
          <Text size="sm">
            <Ltr>{file.name}</Ltr> · <Ltr>{formatBytes(file.size)}</Ltr>
          </Text>
        )}
        {templateError ? <ErrorNotice error={templateError} /> : null}
        {(clientError || serverMessage) && (
          <Alert color="red" icon={<IconAlertTriangle aria-hidden />} role="alert">
            {clientError ?? serverMessage}
          </Alert>
        )}
        {importCsv.error && !serverMessage ? <ErrorNotice error={importCsv.error} /> : null}
        {report && <ImportReportView report={report} />}
      </Stack>
    </Card>
  );
}

function ImportReportView({ report }: { report: ImportReport }) {
  const { t } = useTranslation('admin');
  return (
    <Stack gap="xs" role="status">
      <Alert color={report.rejected.length ? 'yellow' : 'teal'} icon={report.rejected.length ? <IconAlertTriangle aria-hidden /> : <IconCheck aria-hidden />}>
        {t('csv.report', { added: report.added, updated: report.updated, rejected: report.rejected.length })}
      </Alert>
      {report.rejected.length > 0 && (
        <Table.ScrollContainer minWidth={360} mah={260}>
          <Table striped withTableBorder fz="sm">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t('csv.col.row')}</Table.Th>
                <Table.Th>{t('csv.col.code')}</Table.Th>
                <Table.Th>{t('csv.col.reason')}</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {report.rejected.map((r) => (
                <Table.Tr key={`${r.row}-${r.code ?? ''}`}>
                  <Table.Td>
                    <Ltr>{r.row}</Ltr>
                  </Table.Td>
                  <Table.Td>{r.code ? <Ltr>{r.code}</Ltr> : '—'}</Table.Td>
                  <Table.Td>{t(`csv.reason.${r.reason}`)}</Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
    </Stack>
  );
}
