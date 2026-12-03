import { useCallback, useEffect, useRef, useState } from 'react';
import { Notification, Portal } from '@mantine/core';
import { IconCheck } from '@tabler/icons-react';

/**
 * The "Saved" toast of W-43: shown for 3 s, the page stays. The app has no notifications provider,
 * so this is a small self-contained toast. Announced to screen readers (role="status").
 */
export function useSavedToast(durationMs = 3000) {
  const [message, setMessage] = useState<string | null>(null);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);

  const show = useCallback(
    (text: string) => {
      if (timer.current) clearTimeout(timer.current);
      setMessage(text);
      timer.current = setTimeout(() => setMessage(null), durationMs);
    },
    [durationMs],
  );

  useEffect(() => () => {
    if (timer.current) clearTimeout(timer.current);
  }, []);

  const node = message ? (
    <Portal>
      <div
        role="status"
        style={{
          position: 'fixed',
          insetBlockEnd: 'var(--mantine-spacing-lg)',
          insetInline: 'var(--mantine-spacing-md)',
          display: 'flex',
          justifyContent: 'center',
          zIndex: 400,
          pointerEvents: 'none',
        }}
      >
        <Notification icon={<IconCheck size={18} aria-hidden />} color="teal" withCloseButton={false} style={{ pointerEvents: 'auto' }}>
          {message}
        </Notification>
      </div>
    </Portal>
  ) : null;

  return { show, node };
}
