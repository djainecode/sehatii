import { useMutation } from '@tanstack/react-query';
import { api } from '../../../shared/api/client';
import { unwrap } from '../../../shared/api/errors';
import type { components } from '../../../shared/api/schema';

export type ApplicationReceipt = components['schemas']['ApplicationReceipt'];

/** The fields of DOC-01; `document` is the chosen file (CMP-D4). */
export type ApplicationInput = Omit<components['schemas']['ApplicationSubmission'], 'document'> & { document: File };

/**
 * EP-050: one multipart request, the fields plus one file (S4-44), so a validation error never loses the file.
 * The browser sets the multipart boundary itself.
 */
export function useSubmitApplication() {
  return useMutation({
    mutationFn: async (input: ApplicationInput): Promise<ApplicationReceipt> =>
      unwrap(
        await api.POST('/api/v1/applications', {
          body: { ...input, document: input.document as unknown as string },
          bodySerializer: (body) => {
            const form = new FormData();
            for (const [key, value] of Object.entries(body)) {
              if (value === undefined || value === null || value === '') continue;
              form.append(key, value as string | Blob);
            }
            return form;
          },
        }),
      ),
  });
}
