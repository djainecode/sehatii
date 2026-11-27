import { useEffect, useMemo, useState } from 'react';
import { MapContainer, Marker, TileLayer, useMap } from 'react-leaflet';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import { Alert } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { ALGERIA_CENTRE, MAP_ATTRIBUTION, MAP_TILE_URL } from '../../../shared/lib/config';
import type { SearchResult } from '../api/useSearchDoctors';
import classes from './ResultsMap.module.css';

type Pin = { key: string; slug: string; lat: number; lng: number; n: number };

function FitBounds({ pins }: { pins: Pin[] }) {
  const map = useMap();
  useEffect(() => {
    if (pins.length === 0) return;
    if (pins.length === 1) map.setView([pins[0].lat, pins[0].lng], 14);
    else map.fitBounds(L.latLngBounds(pins.map((p) => [p.lat, p.lng] as [number, number])), { padding: [32, 32] });
  }, [pins, map]);
  return null;
}

type Props = { results: SearchResult[]; highlightedSlug: string | null; onSelect: (slug: string) => void };

/** The map is geography: it is never mirrored in right-to-left. A numbered pin matches the card number. */
export function ResultsMap({ results, highlightedSlug, onSelect }: Props) {
  const { t } = useTranslation('search');
  const [tileErrors, setTileErrors] = useState(0);

  const pins = useMemo<Pin[]>(
    () =>
      results.flatMap((r, i) =>
        r.offerings
          .filter((o) => o.point)
          .map((o) => ({ key: `${r.doctor.slug}-${o.id}`, slug: r.doctor.slug, lat: o.point!.lat, lng: o.point!.lng, n: i + 1 })),
      ),
    [results],
  );

  if (tileErrors > 3) {
    return (
      <Alert color="gray" role="status">
        {t('map.unavailable')}
      </Alert>
    );
  }

  return (
    <div className={classes.map} dir="ltr">
      <MapContainer
        center={ALGERIA_CENTRE}
        zoom={5}
        scrollWheelZoom={false}
        dragging={!L.Browser.mobile}
        className={classes.container}
        aria-label={t('map.label')}
      >
        <TileLayer url={MAP_TILE_URL} attribution={MAP_ATTRIBUTION} eventHandlers={{ tileerror: () => setTileErrors((n) => n + 1) }} />
        <FitBounds pins={pins} />
        {pins.map((p) => (
          <Marker
            key={p.key}
            position={[p.lat, p.lng]}
            icon={L.divIcon({
              className: classes.pin,
              html: `<span data-active="${p.slug === highlightedSlug}">${p.n}</span>`,
              iconSize: [32, 32],
            })}
            eventHandlers={{ click: () => onSelect(p.slug) }}
          />
        ))}
      </MapContainer>
    </div>
  );
}
