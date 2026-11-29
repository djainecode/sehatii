import i18n from '../../app/i18n';

/** The visitor's language, sent as Accept-Language on the calls that translate labels. */
export const acceptLanguage = (): 'ar' | 'fr' | 'en' => {
  const l = i18n.language.slice(0, 2);
  return l === 'ar' || l === 'fr' ? l : 'en';
};
