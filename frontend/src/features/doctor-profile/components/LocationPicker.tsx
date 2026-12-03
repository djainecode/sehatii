import { useEffect, useMemo, useState } from 'react';
import { AttributionControl, MapContainer, Marker, TileLayer, ZoomControl, useMap, useMapEvents } from 'react-leaflet';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import { Alert, Button, Grid, Input, Select, Stack, Text, TextInput } from '@mantine/core';
import { useDirection } from '@mantine/core';
import { IconCurrentLocation } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { useCommunes, useWilayas } from '../../search/api/reference';
import { ALGERIA_CENTRE, MAP_ATTRIBUTION, MAP_TILE_URL } from '../../../shared/lib/config';
import { Ltr } from '../../../shared/ui/Ltr';
import classes from './LocationPicker.module.css';

export type LocationValue = {
  addressLine: string;
  wilayaCode: string;
  communeCode: string;
  lat: number | null;
  lng: number | null;
};

export const emptyLocation: LocationValue = { addressLine: '', wilayaCode: '', communeCode: '', lat: null, lng: null };

type Errors = Partial<Record<'addressLine' | 'wilayaCode' | 'communeCode' | 'point', string>>;

type Props = {
  value: LocationValue;
  onChange: (value: LocationValue) => void;
  errors?: Errors;
};

/** Algeria's bounding box from GeoPoint (lat 18..38, lng -9..12): a pin outside it is never set. */
const inAlgeria = (lat: number, lng: number) => lat >= 18 && lat <= 38 && lng >= -9 && lng <= 12;
const round = (n: number) => Math.round(n * 1e6) / 1e6;

function ClickToPin({ onPin }: { onPin: (lat: number, lng: number) => void }) {
  useMapEvents({ click: (e) => onPin(e.latlng.lat, e.latlng.lng) });
  return null;
}

function Recentre({ centre, zoom }: { centre: [number, number]; zoom: number }) {
  const map = useMap();
  useEffect(() => {
    map.setView(centre, zoom);
  }, [centre, zoom, map]);
  return null;
}

const pinIcon = L.divIcon({ className: classes.pin, html: '<span></span>', iconSize: [28, 28], iconAnchor: [14, 28] });

/**
 * CMP-12: location picker with a map pin (DOC-06, cabinet and clinic). Address line, wilaya then commune, a map where a tap
 * or a drag sets the pin, "Use my location" (HTTPS only), and read-only latitude and longitude, which are also the
 * keyboard-friendly read-out of the pin. The map is geography and is never mirrored; in Arabic the zoom control and the
 * attribution move to the start edge (correction CN-5).
 */
export function LocationPicker({ value, onChange, errors = {} }: Props) {
  const { t } = useTranslation('doctorProfile');
  const { dir } = useDirection();
  const wilayas = useWilayas();
  const communes = useCommunes(value.wilayaCode || undefined);
  const [geoError, setGeoError] = useState<string | null>(null);
  const [locating, setLocating] = useState(false);
  const [tileErrors, setTileErrors] = useState(0);

  const set = (patch: Partial<LocationValue>) => onChange({ ...value, ...patch });
  const pin = (lat: number, lng: number) => {
    if (inAlgeria(lat, lng)) set({ lat: round(lat), lng: round(lng) });
  };

  // Where the map looks: the pin, else the chosen commune, else the wilaya, else Algeria.
  const commune = communes.data?.find((c) => c.code === value.communeCode);
  const wilaya = wilayas.data?.find((w) => w.code === value.wilayaCode);
  const hasPin = value.lat !== null && value.lng !== null;
  const view = useMemo<{ centre: [number, number]; zoom: number }>(() => {
    if (hasPin) return { centre: [value.lat!, value.lng!], zoom: 16 };
    if (commune?.centre) return { centre: [commune.centre.lat, commune.centre.lng], zoom: 14 };
    if (wilaya?.centre) return { centre: [wilaya.centre.lat, wilaya.centre.lng], zoom: 10 };
    return { centre: ALGERIA_CENTRE, zoom: 5 };
    // Recentre only when the chosen place changes, not on every drag of the pin.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [commune?.code, wilaya?.code, hasPin]);

  const useMyLocation = () => {
    setGeoError(null);
    if (!('geolocation' in navigator) || !window.isSecureContext) {
      setGeoError(t('location.geoUnavailable'));
      return;
    }
    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      (p) => {
        setLocating(false);
        if (inAlgeria(p.coords.latitude, p.coords.longitude)) pin(p.coords.latitude, p.coords.longitude);
        else setGeoError(t('location.outsideAlgeria'));
      },
      () => {
        setLocating(false);
        setGeoError(t('location.geoDenied'));
      },
      { enableHighAccuracy: true, timeout: 10000 },
    );
  };

  return (
    <Stack gap="sm">
      <TextInput
        label={t('location.addressLine')}
        description={t('location.addressHelp')}
        inputWrapperOrder={['label', 'input', 'description', 'error']}
        required
        maxLength={200}
        value={value.addressLine}
        onChange={(e) => set({ addressLine: e.currentTarget.value })}
        error={errors.addressLine}
      />
      <Grid gap="sm">
        <Grid.Col span={{ base: 12, sm: 6 }}>
          <Select
            label={t('location.wilaya')}
            placeholder={t('choose')}
            required
            searchable
            data={(wilayas.data ?? []).map((w) => ({ value: w.code, label: `${w.code} · ${w.label}` }))}
            value={value.wilayaCode || null}
            onChange={(v) => set({ wilayaCode: v ?? '', communeCode: '' })}
            error={errors.wilayaCode ?? (wilayas.isError ? t('listFailed') : undefined)}
            nothingFoundMessage={t('noMatch')}
          />
        </Grid.Col>
        <Grid.Col span={{ base: 12, sm: 6 }}>
          <Select
            label={t('location.commune')}
            placeholder={value.wilayaCode ? t('choose') : t('location.wilayaFirst')}
            required
            searchable
            disabled={!value.wilayaCode || communes.isLoading}
            data={(communes.data ?? []).map((c) => ({ value: c.code, label: c.label }))}
            value={value.communeCode || null}
            onChange={(v) => set({ communeCode: v ?? '' })}
            error={errors.communeCode ?? (communes.isError ? t('listFailed') : undefined)}
            nothingFoundMessage={t('noMatch')}
          />
        </Grid.Col>
      </Grid>

      <Input.Wrapper label={t('location.pin')} required error={errors.point} description={t('location.pinHelp')} inputWrapperOrder={['label', 'description', 'input', 'error']}>
        {tileErrors > 3 ? (
          <Alert color="gray" role="status" mt={4}>
            {t('location.mapUnavailable')}
          </Alert>
        ) : (
          <div className={classes.map} dir="ltr" style={{ marginBlockStart: 4 }}>
            <MapContainer
              center={view.centre}
              zoom={view.zoom}
              scrollWheelZoom={false}
              dragging={!L.Browser.mobile}
              zoomControl={false}
              attributionControl={false}
              className={classes.container}
            >
              <TileLayer url={MAP_TILE_URL} eventHandlers={{ tileerror: () => setTileErrors((n) => n + 1) }} />
              <ZoomControl position={dir === 'rtl' ? 'topright' : 'topleft'} />
              <AttributionControl position={dir === 'rtl' ? 'bottomleft' : 'bottomright'} prefix={MAP_ATTRIBUTION} />
              <Recentre centre={view.centre} zoom={view.zoom} />
              <ClickToPin onPin={pin} />
              {hasPin && (
                <Marker
                  position={[value.lat!, value.lng!]}
                  icon={pinIcon}
                  draggable
                  eventHandlers={{ dragend: (e) => pin((e.target as L.Marker).getLatLng().lat, (e.target as L.Marker).getLatLng().lng) }}
                />
              )}
            </MapContainer>
          </div>
        )}
      </Input.Wrapper>

      <Button
        variant="default"
        leftSection={<IconCurrentLocation size={16} aria-hidden />}
        onClick={useMyLocation}
        loading={locating}
        style={{ alignSelf: 'flex-start', minHeight: 'var(--touch-target)' }}
      >
        {t('location.useMine')}
      </Button>
      {geoError && (
        <Text size="sm" c="red">
          {geoError}
        </Text>
      )}
      <Text size="sm" c="dimmed" aria-live="polite">
        {hasPin ? (
          <>
            {t('location.lat')} <Ltr>{value.lat!.toFixed(4)}</Ltr> · {t('location.lng')} <Ltr>{value.lng!.toFixed(4)}</Ltr>
          </>
        ) : (
          t('location.noPin')
        )}
      </Text>
    </Stack>
  );
}
