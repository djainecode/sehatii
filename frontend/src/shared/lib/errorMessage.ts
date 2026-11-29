import type { TFunction } from 'i18next';
import { ApiError } from '../api/errors';

/** The translated message for an error. Never the developer message from the server. */
export function errorMessage(t: TFunction, error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 429 && error.retryAfter && !error.code?.startsWith('OTP_')) return t('waitRetry', { seconds: error.retryAfter });
    if (error.code && t(`errors.${error.code}`, { defaultValue: '' })) {
      if (error.code === 'OTP_INVALID') {
        const left = Number(error.params.attemptsLeft);
        return Number.isFinite(left) ? t('otp.wrong', { count: left }) : t('errors.OTP_INVALID');
      }
      return t(`errors.${error.code}`);
    }
    if (error.status === 429) return t('waitRetry', { seconds: error.retryAfter ?? 60 });
    return t('errors.unknown');
  }
  if (error instanceof TypeError) return __USE_MOCK__ ? t('errors.mockDown') : t('errors.network');
  return t('errors.unknown');
}

export function requestIdOf(error: unknown): string | undefined {
  return error instanceof ApiError ? error.problem?.requestId : undefined;
}

export function codeOfError(error: unknown) {
  return error instanceof ApiError ? error.code : undefined;
}
