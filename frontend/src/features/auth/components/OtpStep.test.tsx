import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { MantineProvider } from '@mantine/core';
import { OtpStep } from './OtpStep';
import '../../../shared/i18n/i18n';

function renderWithMantine(ui: React.ReactNode) {
  return render(<MantineProvider>{ui}</MantineProvider>);
}

describe('OtpStep (CMP-03)', () => {
  it('renders 6 input boxes', () => {
    renderWithMantine(
      <OtpStep
        phone="+213 550 12 34 56"
        onVerify={vi.fn()}
        onResend={vi.fn()}
        isVerifying={false}
        error={null}
      />
    );

    const inputs = screen.getAllByRole('textbox');
    expect(inputs).toHaveLength(6);
  });

  it('calls onVerify when submit button is pressed and code is complete', async () => {
    const onVerify = vi.fn().mockResolvedValue(undefined);
    renderWithMantine(
      <OtpStep
        phone="+213 550 12 34 56"
        onVerify={onVerify}
        onResend={vi.fn()}
        isVerifying={false}
        error={null}
      />
    );

    const inputs = screen.getAllByRole('textbox');
    ['1', '2', '3', '4', '5', '6'].forEach((digit, i) => {
      fireEvent.change(inputs[i], { target: { value: digit } });
    });

    const submitBtn = screen.getByRole('button', { name: /verify/i });
    expect(submitBtn).toBeEnabled();
    fireEvent.click(submitBtn);

    expect(onVerify).toHaveBeenCalledWith('123456');
  });
});
