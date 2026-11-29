
import { describe, it, expect } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MantineProvider } from '@mantine/core';
import { FormErrorFieldSet, extractFieldErrors } from './FormErrorFieldSet';
import { ApiError, type Problem } from '../../api/errors';
import '../../../shared/i18n/i18n';

function renderWithMantine(ui: React.ReactNode) {
  return render(<MantineProvider>{ui}</MantineProvider>);
}

function createApiError(): ApiError {
  return new ApiError(
    400,
    {
      code: 'VALIDATION_FAILED',
      fieldErrors: [
        { field: 'email', code: 'INVALID_FORMAT' },
        { field: 'password', code: 'TOO_SHORT' },
      ],
    } as Problem,
  );
}

describe('FormErrorFieldSet (CMP-11)', () => {
  it('renders nothing when error is null', () => {
    renderWithMantine(<FormErrorFieldSet error={null} />);

    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('renders alert with error code message and field errors', () => {
    renderWithMantine(
      <FormErrorFieldSet error={createApiError()} />,
    );

    expect(screen.getByRole('alert')).toBeInTheDocument();
    expect(screen.getAllByText(/email/i).length).toBeGreaterThan(0);
    expect(screen.getByText(/Invalid format/i)).toBeInTheDocument();
  });

  it('correctly extracts field errors map', () => {
    const error = new ApiError(
      400,
      {
        code: 'VALIDATION_FAILED',
        fieldErrors: [{ field: 'phone', code: 'REQUIRED' }],
      } as Problem,
    );

    const map = extractFieldErrors(error);

    expect(map).toEqual({ phone: 'REQUIRED' });
  });
});
