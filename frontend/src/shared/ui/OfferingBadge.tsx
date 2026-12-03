import { IconBuildingHospital, IconHome, IconStethoscope, IconVideo } from '@tabler/icons-react';
import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import type { components } from '../api/schema';
import classes from './OfferingBadge.module.css';

export type OfferingType = components['schemas']['OfferingType'];

export const OFFERING_TYPES: OfferingType[] = ['CABINET', 'CLINIC', 'VIDEO', 'HOME'];

const ICONS: Record<OfferingType, ReactNode> = {
  CABINET: <IconStethoscope size={16} aria-hidden />,
  CLINIC: <IconBuildingHospital size={16} aria-hidden />,
  VIDEO: <IconVideo size={16} aria-hidden />,
  HOME: <IconHome size={16} aria-hidden />,
};

/** The pattern class of a type, for the bands of the week grid (CMP-D1). */
export const offeringPatternClass = (type: OfferingType) => classes[type];

type Props = {
  type: OfferingType;
  selected?: boolean;
  /** Inactive, or a window that belongs to another offering: dashed and muted. */
  state?: 'active' | 'off';
};

/**
 * CMP-D2: offering type badge. Icon + word + pattern swatch; the type is never told by colour alone (W-41).
 * In right-to-left the icon stays at the start side because the badge is a flex row.
 */
export function OfferingBadge({ type, selected, state = 'active' }: Props) {
  const { t } = useTranslation('practiceUi');
  return (
    <span className={classes.badge} data-selected={selected || undefined} data-off={state === 'off' || undefined}>
      {ICONS[type]}
      <span>{t(`offering.${type}`)}</span>
      <span className={`${classes.swatch} ${classes[type]}`} aria-hidden />
    </span>
  );
}
