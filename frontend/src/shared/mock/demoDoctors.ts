
/**
 * Demo data for the mock server only (never used against the real backend):
 * the Prism mock answers every search with the same doctor and with past dates,
 * so nothing could be filtered or booked. These doctors and their free times
 * follow the contract's shapes; times are generated from today, in Algeria time.
 */
import dayjs from 'dayjs';
import type { components } from '../api/schema';
import { addDaysLocal, todayLocal } from '../lib/format';
import { MAX_HORIZON_DAYS } from '../lib/config';

type Lang = 'en' | 'ar' | 'fr';
type L3 = Record<Lang, string>;

const langOf = (language: string): Lang =>
  language.startsWith('ar')
    ? 'ar'
    : language.startsWith('fr')
      ? 'fr'
      : 'en';

const WILAYAS: {
  code: string;
  label: L3;
  centre: { lat: number; lng: number };
}[] = [
  {
    code: '16',
    label: { en: 'Algiers', ar: 'الجزائر', fr: 'Alger' },
    centre: { lat: 36.7538, lng: 3.0588 },
  },
  {
    code: '35',
    label: { en: 'Boumerdès', ar: 'بومرداس', fr: 'Boumerdès' },
    centre: { lat: 36.7664, lng: 3.4772 },
  },
];

const SPECIALTIES: {
  kind: 'SPECIALTY';
  code: string;
  label: L3;
}[] = [
  {
    kind: 'SPECIALTY',
    code: 'DENTISTRY',
    label: {
      en: 'Dentistry',
      ar: 'طب الأسنان',
      fr: 'Dentisterie',
    },
  },
  {
    kind: 'SPECIALTY',
    code: 'GENERAL_MEDICINE',
    label: {
      en: 'General medicine',
      ar: 'الطب العام',
      fr: 'Médecine générale',
    },
  },
];

// Mock-only commune data.
// Synthetic labels are used where a demo doctor references a code
// that does not have a specific label in this mock dataset.
const COMMUNES: Record<
  string,
  { code: string; wilayaCode: string; label: L3 }[]
> = {
  '16': [
    {
      code: '1601',
      wilayaCode: '16',
      label: {
        en: 'Algiers Centre',
        ar: 'الجزائر الوسطى',
        fr: 'Alger Centre',
      },
    },
    {
      code: '1613',
      wilayaCode: '16',
      label: {
        en: 'Demo commune 1613',
        ar: 'بلدية تجريبية 1613',
        fr: 'Commune démo 1613',
      },
    },
    {
      code: '1618',
      wilayaCode: '16',
      label: {
        en: 'Kouba',
        ar: 'القبة',
        fr: 'Kouba',
      },
    },
    {
      code: '1621',
      wilayaCode: '16',
      label: {
        en: 'Demo commune 1621',
        ar: 'بلدية تجريبية 1621',
        fr: 'Commune démo 1621',
      },
    },
    {
      code: '1628',
      wilayaCode: '16',
      label: {
        en: 'Hydra',
        ar: 'حيدرة',
        fr: 'Hydra',
      },
    },
    {
      code: '1643',
      wilayaCode: '16',
      label: {
        en: 'Demo commune 1643',
        ar: 'بلدية تجريبية 1643',
        fr: 'Commune démo 1643',
      },
    },
    {
      code: '1644',
      wilayaCode: '16',
      label: {
        en: 'Demo commune 1644',
        ar: 'بلدية تجريبية 1644',
        fr: 'Commune démo 1644',
      },
    },
  ],
  '35': [
    {
      code: '3501',
      wilayaCode: '35',
      label: {
        en: 'Boumerdès',
        ar: 'بومرداس',
        fr: 'Boumerdès',
      },
    },
    {
      code: '3502',
      wilayaCode: '35',
      label: {
        en: 'Boudouaou',
        ar: 'بودواو',
        fr: 'Boudouaou',
      },
    },
    {
      code: '3504',
      wilayaCode: '35',
      label: {
        en: 'Demo commune 3504',
        ar: 'بلدية تجريبية 3504',
        fr: 'Commune démo 3504',
      },
    },
    {
      code: '3514',
      wilayaCode: '35',
      label: {
        en: 'Demo commune 3514',
        ar: 'بلدية تجريبية 3514',
        fr: 'Commune démo 3514',
      },
    },
    {
      code: '3523',
      wilayaCode: '35',
      label: {
        en: 'Demo commune 3523',
        ar: 'بلدية تجريبية 3523',
        fr: 'Commune démo 3523',
      },
    },
    {
      code: '3531',
      wilayaCode: '35',
      label: {
        en: 'Demo commune 3531',
        ar: 'بلدية تجريبية 3531',
        fr: 'Commune démo 3531',
      },
    },
  ],
};

type Card = components['schemas']['DoctorCard'];
type SearchResult = components['schemas']['SearchResult'];
type PublicDoctor = components['schemas']['PublicDoctor'];
type Slot = components['schemas']['Slot'];

type Demo = {
  slug: string;
  first: string;
  family: string;
  specialty: 'DENTISTRY' | 'GENERAL_MEDICINE';
  communeCode: string;
  street: string;
  price: number;
  video: boolean;
  coverage: boolean;
  languages: ('ar' | 'fr' | 'en')[];
  dayOff: number;
};

const D = (
  slug: string,
  first: string,
  family: string,
  specialty: Demo['specialty'],
  communeCode: string,
  street: string,
  price: number,
  video: boolean,
  coverage: boolean,
  languages: Demo['languages'],
  dayOff: number,
): Demo => ({
  slug,
  first,
  family,
  specialty,
  communeCode,
  street,
  price,
  video,
  coverage,
  languages,
  dayOff,
});

export const DEMO_DOCTORS: Demo[] = [
  D('amel-benali', 'Amel', 'Benali', 'DENTISTRY', '1621', '12 Rue des Frères Bouchama', 3000, false, true, ['ar', 'fr'], 3),
  D('karim-haddad', 'Karim', 'Haddad', 'DENTISTRY', '1628', '5 Rue Mohamed Belouizdad', 4500, true, false, ['fr', 'en'], 2),
  D('lynda-merabet', 'Lynda', 'Merabet', 'DENTISTRY', '1613', '24 Boulevard de la Liberté', 2500, false, true, ['ar', 'fr'], 4),
  D('yacine-ouali', 'Yacine', 'Ouali', 'DENTISTRY', '3501', '3 Cité 1er Novembre', 2800, false, false, ['ar', 'fr'], 1),
  D('sabrina-djerad', 'Sabrina', 'Djerad', 'DENTISTRY', '3514', '18 Rue de la Gare', 2600, true, true, ['ar', 'fr', 'en'], 3),
  D('nabil-chikhi', 'Nabil', 'Chikhi', 'DENTISTRY', '3504', '9 Avenue de l\'ALN', 2400, false, true, ['ar'], 2),
  D('samir-boudiaf', 'Samir', 'Boudiaf', 'GENERAL_MEDICINE', '1601', '7 Rue Didouche Mourad', 2000, true, true, ['ar', 'fr', 'en'], 3),
  D('nadia-kaci', 'Nadia', 'Kaci', 'GENERAL_MEDICINE', '1644', '30 Route Nationale 11', 1800, false, true, ['ar', 'fr'], 1),
  D('rachid-mezghenna', 'Rachid', 'Mezghenna', 'GENERAL_MEDICINE', '1643', '14 Cité des Palmiers', 1500, false, false, ['ar'], 4),
  D('fatima-zerrouki', 'Fatima', 'Zerrouki', 'GENERAL_MEDICINE', '3502', '2 Rue de l\'Indépendance', 1600, false, true, ['ar', 'fr'], 2),
  D('mourad-belkacem', 'Mourad', 'Belkacem', 'GENERAL_MEDICINE', '3523', '11 Rue du Port', 1700, true, false, ['ar', 'fr'], 3),
  D('imane-slimani', 'Imane', 'Slimani', 'GENERAL_MEDICINE', '3531', '6 Cité Ben Aknoun', 1500, false, true, ['ar', 'fr', 'en'], 1),
];

const LANG_LABEL: Record<string, Record<Lang, string>> = {
  ar: { en: 'Arabic', ar: 'العربية', fr: 'Arabe' },
  fr: { en: 'French', ar: 'الفرنسية', fr: 'Français' },
  en: { en: 'English', ar: 'الإنجليزية', fr: 'Anglais' },
};

const idx = (s: string) => DEMO_DOCTORS.findIndex((d) => d.slug === s);
const cabinetId = (d: Demo) => (idx(d.slug) + 1) * 10 + 1;
const videoId = (d: Demo) => (idx(d.slug) + 1) * 10 + 2;
const slotMinutes = (d: Demo) => (d.specialty === 'DENTISTRY' ? 30 : 20);

function commune(d: Demo, lang: Lang) {
  const wilayaCode = d.communeCode.slice(0, 2);
  const communes = COMMUNES[wilayaCode];
  const w = WILAYAS.find((x) => x.code === wilayaCode);

  if (!w) {
    throw new Error(
      `Unknown wilaya code "${wilayaCode}" for demo doctor "${d.slug}"`,
    );
  }

  if (!communes) {
    throw new Error(
      `No commune dataset found for wilaya "${wilayaCode}"`,
    );
  }

  const c = communes.find((x) => x.code === d.communeCode);

  if (!c) {
    throw new Error(
      `Unknown commune code "${d.communeCode}" for demo doctor "${d.slug}"`,
    );
  }

  const n = communes.indexOf(c);

  // A stable position around the wilaya centre, different for every commune.
  const point = {
    lat: w.centre.lat + (((n * 7) % 11) - 5) * 0.01,
    lng: w.centre.lng + (((n * 5) % 13) - 6) * 0.012,
  };

  return {
    wilaya: {
      code: wilayaCode,
      label: w.label[lang],
    },
    commune: {
      code: c.code,
      label: c.label[lang],
    },
    point,
  };
}

const hash = (s: string) =>
  [...s].reduce((h, ch) => (h * 31 + ch.charCodeAt(0)) >>> 0, 7);

/** Free times of one doctor on one local date. */
function slotsOn(d: Demo, date: string, minutes: number): Slot[] {
  const day = dayjs(date).day();

  if (day === 5 || day === d.dayOff) return [];

  const out: Slot[] = [];
  const earliest = Date.now() + 2 * 3_600_000;

  for (const [from, to] of [[9 * 60, 12 * 60], [14 * 60, 17 * 60]]) {
    for (let m = from; m + minutes <= to; m += minutes) {
      const local = dayjs(`${date}T00:00:00`).add(m, 'minute');
      const start = local.subtract(1, 'hour');

      if (hash(`${d.slug}${date}${m}`) % 4 === 0) continue;

      const startMs = Date.parse(
        `${start.format('YYYY-MM-DDTHH:mm:ss')}Z`,
      );

      if (startMs < earliest) continue;

      const iso = (ms: number) =>
        new Date(ms).toISOString().replace(/\.\d{3}Z$/, 'Z');

      out.push({
        startAt: iso(startMs),
        endAt: iso(startMs + minutes * 60_000),
      });
    }
  }

  return out;
}

const horizonDays = () =>
  Array.from(
    { length: MAX_HORIZON_DAYS },
    (_, i) => addDaysLocal(todayLocal(), i),
  );

function card(d: Demo, lang: Lang): Card {
  const spec = SPECIALTIES.find((s) => s.code === d.specialty)!;

  return {
    slug: d.slug,
    firstName: d.first,
    familyName: d.family,
    specialtyLabel: spec.label[lang],
    photoUrl: null,
    verified: true,
    locationLine: {
      kind: 'COMMUNE',
      label: commune(d, lang).commune.label,
    },
    spokenLanguages: d.languages.map((c) => ({
      code: c,
      label: LANG_LABEL[c][lang],
    })),
    coverageAgreement: d.coverage,
    videoAvailable: d.video,
    phoneOnly: false,
    publicPhone: null,
  } as Card;
}

type Params = {
  visitType: 'IN_PERSON' | 'VIDEO' | 'HOME';
  specialtyCode?: string;
  wilayaCode?: string;
  communeCode?: string;
  from?: string;
  to?: string;
  spokenLanguage?: string;
  coverageAgreement?: boolean;
  minPrice?: number;
  maxPrice?: number;
  sort: 'EARLIEST' | 'NAME' | 'PRICE';
  page: number;
  size: number;
};

export function searchDemo(p: Params, language: string) {
  const lang = langOf(language);

  const rows = DEMO_DOCTORS.filter((d) => {
    if (p.visitType === 'HOME') return false;
    if (p.visitType === 'VIDEO' && !d.video) return false;
    if (p.specialtyCode && d.specialty !== p.specialtyCode) return false;

    if (
      p.visitType !== 'VIDEO' &&
      p.wilayaCode &&
      !d.communeCode.startsWith(p.wilayaCode)
    ) {
      return false;
    }

    if (
      p.visitType !== 'VIDEO' &&
      p.communeCode &&
      d.communeCode !== p.communeCode
    ) {
      return false;
    }

    if (
      p.spokenLanguage &&
      !d.languages.includes(p.spokenLanguage as 'ar' | 'fr' | 'en')
    ) {
      return false;
    }

    if (p.coverageAgreement && !d.coverage) return false;
    if (p.minPrice !== undefined && d.price < p.minPrice) return false;
    if (p.maxPrice !== undefined && d.price > p.maxPrice) return false;

    return true;
  }).map((d) => {
    const offeringId =
      p.visitType === 'VIDEO' ? videoId(d) : cabinetId(d);

    const days = horizonDays().filter(
      (x) => (!p.from || x >= p.from) && (!p.to || x <= p.to),
    );

    const firstDate = days.find(
      (x) => slotsOn(d, x, slotMinutes(d)).length > 0,
    );

    const firstSlots = firstDate
      ? slotsOn(d, firstDate, slotMinutes(d))
      : [];

    return { d, offeringId, firstDate, firstSlots };
  }).filter((r) => (p.from || p.to ? !!r.firstDate : true));

  rows.sort((a, b) =>
    p.sort === 'NAME'
      ? a.d.family.localeCompare(b.d.family)
      : p.sort === 'PRICE'
        ? a.d.price - b.d.price
        : (a.firstSlots[0]?.startAt ?? '9').localeCompare(
            b.firstSlots[0]?.startAt ?? '9',
          ),
  );

  const start = (p.page - 1) * p.size;

  const items: SearchResult[] = rows
    .slice(start, start + p.size)
    .map(({ d, offeringId, firstDate, firstSlots }) => {
      const c = commune(d, lang);
      const type = DEMO_TYPES[d.specialty][0];

      return {
        doctor: card(d, lang),
        price: {
          amount: d.price,
          forType: type.name[lang],
        },
        offerings: [
          {
            id: cabinetId(d),
            type: 'CABINET',
            locationLine: {
              kind: 'COMMUNE',
              label: c.commune.label,
            },
            point: c.point,
            nextAvailableAt: firstSlots[0]?.startAt ?? null,
          },
          ...(d.video
            ? [
                {
                  id: videoId(d),
                  type: 'VIDEO' as const,
                  locationLine: {
                    kind: 'VIDEO' as const,
                    label: null,
                  },
                  point: null,
                  nextAvailableAt: firstSlots[0]?.startAt ?? null,
                },
              ]
            : []),
        ],
        chips: firstDate
          ? {
              consultationType: {
                id: type.id,
                name: type.name[lang],
                durationMinutes: slotMinutes(d),
              },
              offeringId,
              firstDay: {
                date: firstDate,
                startsAt: firstSlots.slice(0, 6).map((s) => s.startAt),
              },
            }
          : null,
        nextAvailableAt: firstSlots[0]?.startAt ?? null,
      } as SearchResult;
    });

  const spec = SPECIALTIES.find(
    (s) => s.code === p.specialtyCode,
  );

  return {
    term: spec
      ? {
          kind: 'SPECIALTY' as const,
          code: spec.code,
          label: spec.label[lang],
        }
      : null,
    items,
    page: p.page,
    size: p.size,
    totalItems: rows.length,
    totalPages: Math.ceil(rows.length / p.size),
  };
}

const DEMO_TYPES: Record<
  Demo['specialty'],
  { id: number; name: Record<Lang, string> }[]
> = {
  DENTISTRY: [
    {
      id: 1,
      name: {
        en: 'Dental consultation',
        ar: 'استشارة أسنان',
        fr: 'Consultation dentaire',
      },
    },
  ],
  GENERAL_MEDICINE: [
    {
      id: 2,
      name: {
        en: 'General consultation',
        ar: 'استشارة عامة',
        fr: 'Consultation générale',
      },
    },
  ],
};

export function doctorDemo(
  slug: string,
  language: string,
): PublicDoctor | null {
  const d = DEMO_DOCTORS.find((x) => x.slug === slug);

  if (!d) return null;

  const lang = langOf(language);
  const c = commune(d, lang);
  const type = DEMO_TYPES[d.specialty][0];

  const offering = (id: number, kind: 'CABINET' | 'VIDEO') => ({
    id,
    type: kind,
    bookable: true,
    address:
      kind === 'CABINET'
        ? {
            line: d.street,
            wilaya: c.wilaya,
            commune: c.commune,
            point: c.point,
          }
        : null,
    coverageAreas: null,
    slotLengthMinutes: slotMinutes(d),
    price: d.price,
    cancellationWindowHours: 24,
    modificationPolicy: 'FREE',
  });

  return {
    card: card(d, lang),
    fullProfile: true,
    bio: {
      text: {
        en: 'Experienced practitioner welcoming patients of all ages.',
        ar: 'ممارس ذو خبرة يستقبل المرضى من جميع الأعمار.',
        fr: 'Praticien expérimenté qui reçoit les patients de tous âges.',
      }[lang],
      language: lang,
    },
    offerings: [
      offering(cabinetId(d), 'CABINET'),
      ...(d.video ? [offering(videoId(d), 'VIDEO')] : []),
    ],
    consultationTypes: [
      {
        id: type.id,
        name: type.name[lang],
        durationMinutes: slotMinutes(d),
        description: null,
        prices: [
          {
            offeringId: cabinetId(d),
            amount: d.price,
          },
          ...(d.video
            ? [
                {
                  offeringId: videoId(d),
                  amount: d.price,
                },
              ]
            : []),
        ],
      },
    ],
    booking: {
      mode: 'APPOINTMENTS',
      minimumLevel: 'GUEST',
      horizonWeeks: 4,
    },
    indexable: true,
  } as PublicDoctor;
}

const byOffering = (offeringId: number) =>
  DEMO_DOCTORS.find(
    (d) =>
      cabinetId(d) === offeringId ||
      videoId(d) === offeringId,
  );

export function availabilityDemo(
  offeringId: number,
  consultationTypeId: number | null,
  from: string,
  to: string,
) {
  const d = byOffering(offeringId) ?? DEMO_DOCTORS[0];

  const horizonEndDate = addDaysLocal(
    todayLocal(),
    MAX_HORIZON_DAYS - 1,
  );

  return {
    offeringId,
    consultationTypeId,
    horizonEndDate,
    days: horizonDays()
      .filter((x) => x >= from && x <= to)
      .map((date) => ({
        date,
        count: slotsOn(d, date, slotMinutes(d)).length,
      })),
  };
}

export function slotsDemo(
  offeringId: number,
  consultationTypeId: number | null,
  date: string,
) {
  const d = byOffering(offeringId) ?? DEMO_DOCTORS[0];

  return {
    offeringId,
    consultationTypeId,
    date,
    durationMinutes: slotMinutes(d),
    horizonEndDate: addDaysLocal(
      todayLocal(),
      MAX_HORIZON_DAYS - 1,
    ),
    items: slotsOn(d, date, slotMinutes(d)),
  };
}
