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
        },
        ar: {
            common: arCommon,
            auth: arAuth,
            errors: arErrors,
            notifications: arNotifications,
        },
        fr: {
            common: frCommon,
            auth: frAuth,
            errors: frErrors,
            notifications: frNotifications,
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
