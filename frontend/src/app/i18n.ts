import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import LanguageDetector from 'i18next-browser-languagedetector';

import enCommon from '../locales/en/common.json';
import enSearch from '../locales/en/search.json';
import enBooking from '../locales/en/booking.json';
import enAppointments from '../locales/en/appointments.json';
import arCommon from '../locales/ar/common.json';
import arSearch from '../locales/ar/search.json';
import arBooking from '../locales/ar/booking.json';
import arAppointments from '../locales/ar/appointments.json';
import frCommon from '../locales/fr/common.json';
import frSearch from '../locales/fr/search.json';
import frBooking from '../locales/fr/booking.json';
import frAppointments from '../locales/fr/appointments.json';
import { DEV3_NAMESPACES, dev3Resources } from '../locales/dev3';

export const LANGUAGES = [
  { code: 'en', label: 'English' },
  { code: 'ar', label: 'العربية' },
  { code: 'fr', label: 'Français' },
] as const;

export const NAMESPACES = ['common', 'search', 'booking', 'appointments', ...DEV3_NAMESPACES] as const;

void i18n
  .use(LanguageDetector)
  .use(initReactI18next)
  .init({
    resources: {
      en: { common: enCommon, search: enSearch, booking: enBooking, appointments: enAppointments, ...dev3Resources.en },
      ar: { common: arCommon, search: arSearch, booking: arBooking, appointments: arAppointments, ...dev3Resources.ar },
      fr: { common: frCommon, search: frSearch, booking: frBooking, appointments: frAppointments, ...dev3Resources.fr },
    },
    supportedLngs: ['en', 'ar', 'fr'],
    nonExplicitSupportedLngs: true,
    fallbackLng: 'en',
    ns: NAMESPACES as unknown as string[],
    defaultNS: 'common',
    interpolation: { escapeValue: false },
    // A visitor's choice is kept in the browser and sent as Accept-Language.
    detection: { order: ['localStorage', 'navigator'], lookupLocalStorage: 'sehatii.lang', caches: ['localStorage'] },
  });

export default i18n;
