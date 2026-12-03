import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import LanguageDetector from 'i18next-browser-languagedetector';

import enCommon from '../../locales/en/common.json';
import enAuth from '../../locales/en/auth.json';
import enErrors from '../../locales/en/errors.json';
import enNotifications from '../../locales/en/notifications.json';

import arCommon from '../../locales/ar/common.json';
import arAuth from '../../locales/ar/auth.json';
import arErrors from '../../locales/ar/errors.json';
import arNotifications from '../../locales/ar/notifications.json';

import frCommon from '../../locales/fr/common.json';
import frAuth from '../../locales/fr/auth.json';
import frErrors from '../../locales/fr/errors.json';
import frNotifications from '../../locales/fr/notifications.json';
import enShared from '../../locales/en/shared.json';
import arShared from '../../locales/ar/shared.json';
import frShared from '../../locales/fr/shared.json';
import enSearch from '../../locales/en/search.json';
import arSearch from '../../locales/ar/search.json';
import frSearch from '../../locales/fr/search.json';
import enBooking from '../../locales/en/booking.json';
import arBooking from '../../locales/ar/booking.json';
import frBooking from '../../locales/fr/booking.json';
import enAppointments from '../../locales/en/appointments.json';
import arAppointments from '../../locales/ar/appointments.json';
import frAppointments from '../../locales/fr/appointments.json';
import { dev3Resources } from '../../locales/dev3';

i18n
  .use(LanguageDetector)
  .use(initReactI18next)
  .init({
    resources: {
      en: {
        common: enCommon,
        auth: enAuth,
        errors: enErrors,
        notifications: enNotifications,
        shared: enShared,
        search: enSearch,
        booking: enBooking,
        appointments: enAppointments,
        ...dev3Resources.en,
      },
      ar: {
        common: arCommon,
        auth: arAuth,
        errors: arErrors,
        notifications: arNotifications,
        shared: arShared,
        search: arSearch,
        booking: arBooking,
        appointments: arAppointments,
        ...dev3Resources.ar,
      },
      fr: {
        common: frCommon,
        auth: frAuth,
        errors: frErrors,
        notifications: frNotifications,
        shared: frShared,
        search: frSearch,
        booking: frBooking,
        appointments: frAppointments,
        ...dev3Resources.fr,
      },
    },
    fallbackLng: 'en',
    defaultNS: 'common',
    supportedLngs: ['en', 'ar', 'fr'],
    interpolation: {
      escapeValue: false,
    },
    detection: {
      order: ['localStorage', 'navigator'],
      caches: ['localStorage'],
    },
  });

export default i18n;
