import { Anchor, Container } from '@mantine/core';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { EmptyState } from './EmptyState';

// STAND-IN for SHR-12 (the lead owns the real error and system pages).
export function NotFoundPage() {
  const { t } = useTranslation();
  return (
    <Container size="sm" py="xl">
      <EmptyState
        title={t('notFound.title')}
        body={t('notFound.body')}
        action={
          <Anchor component={Link} to="/">
            {t('nav.search')}
          </Anchor>
        }
      />
    </Container>
  );
}

export function ForbiddenPage() {
  const { t } = useTranslation();
  return (
    <Container size="sm" py="xl">
      <EmptyState title={t('forbidden.title')} body={t('forbidden.body')} />
    </Container>
  );
}
