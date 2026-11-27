import i18n from 'i18next';
import { ApiError } from '../api/errors';

const tr = (key: string, options?: Record<string, unknown>) => i18n.t(key, { ns: 'shared', ...options });
const has = (key: string) => i18n.exists(key, { ns: 'shared' });

/** The translated message for an error. Never the developer message from the server. */
export function errorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 429 && error.retryAfter && !error.code?.startsWith('OTP_')) return tr('waitRetry', { seconds: error.retryAfter });
    if (error.code && has(`errors.${error.code}`)) {
      if (error.code === 'OTP_INVALID') {
        const left = Number(error.params.attemptsLeft);
        return Number.isFinite(left) ? tr('otp.wrong', { count: left }) : tr('errors.OTP_INVALID');
      }
      return tr(`errors.${error.code}`);
    }
    return tr('errors.unknown');
  }
  if (error instanceof TypeError) return __USE_MOCK__ ? tr('errors.mockDown') : tr('errors.network');
  return tr('errors.unknown');
}

export function requestIdOf(error: unknown): string | undefined {
  return error instanceof ApiError ? error.problem?.requestId : undefined;
}

export function codeOfError(error: unknown) {
  return error instanceof ApiError ? error.code : undefined;
}
