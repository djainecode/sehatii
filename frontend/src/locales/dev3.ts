// Developer 3's namespaces (doctor side and admin), one JSON file per feature, plus the shared doctor components.
import enOnboarding from './en/doctor-onboarding.json';
import enAdmin from './en/admin.json';
import enProfile from './en/doctor-profile.json';
import enSchedule from './en/doctor-schedule.json';
import enUi from './en/practice-ui.json';
import enPolicies from './en/doctor-policies.json';
import arOnboarding from './ar/doctor-onboarding.json';
import arAdmin from './ar/admin.json';
import arProfile from './ar/doctor-profile.json';
import arSchedule from './ar/doctor-schedule.json';
import arUi from './ar/practice-ui.json';
import arPolicies from './ar/doctor-policies.json';
import frOnboarding from './fr/doctor-onboarding.json';
import frAdmin from './fr/admin.json';
import frProfile from './fr/doctor-profile.json';
import frSchedule from './fr/doctor-schedule.json';
import frUi from './fr/practice-ui.json';
import frPolicies from './fr/doctor-policies.json';

export const DEV3_NAMESPACES = ['doctorOnboarding', 'admin', 'doctorProfile', 'doctorSchedule', 'practiceUi', 'doctorPolicies'] as const;

export const dev3Resources = {
  en: { doctorOnboarding: enOnboarding, admin: enAdmin, doctorProfile: enProfile, doctorSchedule: enSchedule, practiceUi: enUi, doctorPolicies: enPolicies },
  ar: { doctorOnboarding: arOnboarding, admin: arAdmin, doctorProfile: arProfile, doctorSchedule: arSchedule, practiceUi: arUi, doctorPolicies: arPolicies },
  fr: { doctorOnboarding: frOnboarding, admin: frAdmin, doctorProfile: frProfile, doctorSchedule: frSchedule, practiceUi: frUi, doctorPolicies: frPolicies },
};
