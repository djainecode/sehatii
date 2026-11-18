import { describe, it, expect } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MantineProvider } from '@mantine/core';
import { FormErrorFieldSet, extractFieldErrors } from './FormErrorFieldSet';
import '../../../shared/i18n/i18n';

function renderWithMantine(ui: React.ReactNode) {
  return render(<MantineProvider>{ui}</MantineProvider>);
}

describe('FormErrorFieldSet (CMP-11)', () => {
  it('renders nothing when error is null', () => {
    renderWithMantine(<FormErrorFieldSet error={null} />);
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('renders alert with error code message and field errors', () => {
    renderWithMantine(
      <FormErrorFieldSet
        error={{
          code: 'VALIDATION_FAILED',
          fieldErrors: [
            { field: 'email', code: 'INVALID_EMAIL' },
            { field: 'password', code: 'TOO_SHORT' },
          ],
        }}
      />
    );

    expect(screen.getByRole('alert')).toBeInTheDocument();
    expect(screen.getAllByText(/email/i).length).toBeGreaterThan(0);
    expect(screen.getByText(/Please enter a valid email address/i)).toBeInTheDocument();
  });

  it('correctly extracts field errors map', () => {
    const map = extractFieldErrors({
      code: 'VALIDATION_FAILED',
      fieldErrors: [{ field: 'phone', code: 'REQUIRED' }],
    });
    expect(map).toEqual({ phone: 'REQUIRED' });
  });
});
