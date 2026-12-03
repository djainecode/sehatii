import { beforeEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import i18n from 'i18next';
import { CsvImportPanel } from './CsvImportPanel';
import { fail, ok, renderScreen } from '../test-utils';

const api = vi.hoisted(() => ({ GET: vi.fn(), POST: vi.fn() }));
vi.mock('../../../shared/api/client', () => ({ api }));

const csv = (name = 'specialties.csv', type = 'text/csv') => new File(['code,label_en,label_ar,label_fr\n'], name, { type });

beforeEach(async () => {
  await i18n.changeLanguage('en');
  api.POST.mockReset();
});

describe('CMP-A3 CSV import', () => {
  it('refuses a file that is not a CSV before sending it', async () => {
    const user = userEvent.setup({ applyAccept: false });
    const { container } = renderScreen(<CsvImportPanel kind="specialties" />);
    await user.upload(container.querySelector('input[type="file"]')!, csv('photo.png', 'image/png'));
    expect(await screen.findByRole('alert')).toHaveTextContent('Choose a .csv file.');
    expect(screen.getByRole('button', { name: 'Import' })).toBeDisabled();
    expect(api.POST).not.toHaveBeenCalled();
  });

  it('imports the file and lists the rejected rows by line', async () => {
    api.POST.mockResolvedValue(ok({ added: 12, updated: 3, rejected: [{ row: 7, code: 'dent ist', reason: 'INVALID_CODE' }] }));
    const user = userEvent.setup();
    const { container } = renderScreen(<CsvImportPanel kind="specialties" />);
    await user.upload(container.querySelector('input[type="file"]')!, csv());
    await user.click(screen.getByRole('button', { name: 'Import' }));
    expect(await screen.findByText('12 added, 3 updated, 1 rejected.')).toBeInTheDocument();
    expect(screen.getByText('Code not in the right format')).toBeInTheDocument();
    expect(api.POST).toHaveBeenCalledWith('/api/v1/admin/reference/{kind}/import', expect.objectContaining({ params: { path: { kind: 'specialties' } } }));
  });

  it('explains a header that does not match the template', async () => {
    api.POST.mockResolvedValue(fail(400, { code: 'CSV_INVALID' }));
    const user = userEvent.setup();
    const { container } = renderScreen(<CsvImportPanel kind="specialties" />);
    await user.upload(container.querySelector('input[type="file"]')!, csv());
    await user.click(screen.getByRole('button', { name: 'Import' }));
    expect(await screen.findByRole('alert')).toHaveTextContent("The header row doesn't match this list's template.");
  });
});
