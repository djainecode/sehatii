/**
 * Local reference data: the two demo wilayas (Algiers 16, Boumerdès 35) with all their communes, and two
 * specialties, each in English, Arabic and French. The server stays the source of truth: its items win, and
 * this data fills what it lacks and translates labels (the mock server answers in English only).
 * Codes follow the official numbering (wilaya code + two digits); the backend's codes must match these.
 */
export type Lang = 'en' | 'ar' | 'fr';
type L3 = Record<Lang, string>;

export const WILAYAS: { code: string; label: L3; centre: { lat: number; lng: number } }[] = [
  { code: '16', label: { en: 'Algiers', ar: 'الجزائر', fr: 'Alger' }, centre: { lat: 36.7538, lng: 3.0588 } },
  { code: '35', label: { en: 'Boumerdès', ar: 'بومرداس', fr: 'Boumerdès' }, centre: { lat: 36.7664, lng: 3.4772 } },
];

export const SPECIALTIES: { kind: 'SPECIALTY'; code: string; label: L3; synonyms: string[] }[] = [
  {
    kind: 'SPECIALTY',
    code: 'DENTISTRY',
    label: { en: 'Dentistry', ar: 'طب الأسنان', fr: 'Dentisterie' },
    synonyms: ['dentist', 'dental', 'teeth', 'dentiste', 'chirurgie dentaire', 'dent', 'طبيب أسنان', 'جراح أسنان', 'أسنان'],
  },
  {
    kind: 'SPECIALTY',
    code: 'GENERAL_MEDICINE',
    label: { en: 'General medicine', ar: 'الطب العام', fr: 'Médecine générale' },
    synonyms: ['general practitioner', 'gp', 'family doctor', 'généraliste', 'médecin généraliste', 'médecin de famille', 'طبيب عام', 'طب عام'],
  },
];

// [code, English/French name, Arabic name, French name if different, English name if different]
type C = [string, string, string, string?, string?];

const ALGIERS: C[] = [
  ['1601', 'Alger Centre', 'الجزائر الوسطى', undefined, 'Algiers Centre'],
  ['1602', "Sidi M'Hamed", 'سيدي امحمد'],
  ['1603', 'El Madania', 'المدنية'],
  ['1604', 'Belouizdad', 'بلوزداد'],
  ['1605', 'Bab El Oued', 'باب الواد'],
  ['1606', 'Bologhine', 'بولوغين'],
  ['1607', 'Casbah', 'القصبة'],
  ['1608', 'Oued Koriche', 'وادي قريش'],
  ['1609', 'Bir Mourad Raïs', 'بئر مراد رايس'],
  ['1610', 'El Biar', 'الأبيار'],
  ['1611', 'Bouzareah', 'بوزريعة'],
  ['1612', 'Birkhadem', 'بئر خادم'],
  ['1613', 'El Harrach', 'الحراش'],
  ['1614', 'Baraki', 'براقي'],
  ['1615', 'Oued Smar', 'وادي السمار'],
  ['1616', 'Bourouba', 'بوروبة'],
  ['1617', 'Hussein Dey', 'حسين داي'],
  ['1618', 'Kouba', 'القبة'],
  ['1619', 'Bachdjerrah', 'باش جراح'],
  ['1620', 'Dar El Beïda', 'الدار البيضاء'],
  ['1621', 'Bab Ezzouar', 'باب الزوار'],
  ['1622', 'Ben Aknoun', 'بن عكنون'],
  ['1623', 'Dely Ibrahim', 'دالي إبراهيم'],
  ['1624', 'El Hammamet', 'الحمامات'],
  ['1625', 'Raïs Hamidou', 'الرايس حميدو'],
  ['1626', 'Djasr Kasentina', 'جسر قسنطينة'],
  ['1627', 'El Mouradia', 'المرادية'],
  ['1628', 'Hydra', 'حيدرة'],
  ['1629', 'Mohammadia', 'المحمدية'],
  ['1630', 'Bordj El Kiffan', 'برج الكيفان'],
  ['1631', 'El Magharia', 'المقرية'],
  ['1632', 'Beni Messous', 'بني مسوس'],
  ['1633', 'Les Eucalyptus', 'الصنوبر البحري'],
  ['1634', 'Birtouta', 'بئر توتة'],
  ['1635', 'Tessala El Merdja', 'تسالة المرجة'],
  ['1636', 'Ouled Chebel', 'أولاد شبل'],
  ['1637', 'Sidi Moussa', 'سيدي موسى'],
  ['1638', 'Aïn Taya', 'عين طاية'],
  ['1639', 'Bordj El Bahri', 'برج البحري'],
  ['1640', 'El Marsa', 'المرسى'],
  ['1641', "H'raoua", 'حراوة'],
  ['1642', 'Rouïba', 'الرويبة'],
  ['1643', 'Reghaïa', 'الرغاية'],
  ['1644', 'Aïn Benian', 'عين البنيان'],
  ['1645', 'Staoueli', 'سطاوالي'],
  ['1646', 'Zeralda', 'زرالدة'],
  ['1647', 'Mahelma', 'ماهلمة'],
  ['1648', 'Rahmania', 'الرحمانية'],
  ['1649', 'Souidania', 'السويدانية'],
  ['1650', 'Cheraga', 'الشراقة'],
  ['1651', 'Ouled Fayet', 'أولاد فايت'],
  ['1652', 'El Achour', 'العاشور'],
  ['1653', 'Draria', 'الدرارية'],
  ['1654', 'Douera', 'الدويرة'],
  ['1655', 'Baba Hassen', 'بابا حسن'],
  ['1656', 'Khraicia', 'الخرايسية'],
  ['1657', 'Saoula', 'سعولة'],
];

const BOUMERDES: C[] = [
  ['3501', 'Boumerdès', 'بومرداس'],
  ['3502', 'Boudouaou', 'بودواو'],
  ['3503', 'Afir', 'أعفير'],
  ['3504', 'Bordj Menaïel', 'برج منايل'],
  ['3505', 'Baghlia', 'بغلية'],
  ['3506', 'Sidi Daoud', 'سيدي داود'],
  ['3507', 'Naciria', 'الناصرية'],
  ['3508', 'Djinet', 'جنات'],
  ['3509', 'Isser', 'يسر'],
  ['3510', 'Zemmouri', 'زموري'],
  ['3511', 'Si Mustapha', 'سي مصطفى'],
  ['3512', 'Tidjelabine', 'تيجلابين'],
  ['3513', 'Chabet El Ameur', 'شعبة العامر'],
  ['3514', 'Thenia', 'الثنية'],
  ['3515', 'Timezrit', 'تيزمرت'],
  ['3516', 'Corso', 'قورصو'],
  ['3517', 'Ouled Moussa', 'أولاد موسى'],
  ['3518', 'Larbatache', 'الأربعطاش'],
  ['3519', 'Bouzegza Keddara', 'بوزقزة قدارة'],
  ['3520', 'Taourga', 'تاورقة'],
  ['3521', 'Ouled Aïssa', 'أولاد عيسى'],
  ['3522', 'Ben Choud', 'بن شود'],
  ['3523', 'Dellys', 'دلس'],
  ['3524', 'Ammal', 'عمال'],
  ['3525', 'Beni Amrane', 'بني عمران'],
  ['3526', 'Souk El Had', 'سوق الحد'],
  ['3527', 'Boudouaou El Bahri', 'بودواو البحري'],
  ['3528', 'Ouled Hedadj', 'أولاد هداج'],
  ['3529', 'Leghata', 'لقاطة'],
  ['3530', 'Hammedi', 'حمادي'],
  ['3531', 'Khemis El Khechna', 'خميس الخشنة'],
  ['3532', 'El Kharrouba', 'الخروبة'],
];

const toCommune = (wilayaCode: string) => ([code, name, ar, fr, en]: C) => ({
  code,
  wilayaCode,
  label: { en: en ?? name, ar, fr: fr ?? name } as L3,
});

export const COMMUNES: Record<string, { code: string; wilayaCode: string; label: L3 }[]> = {
  '16': ALGIERS.map(toCommune('16')),
  '35': BOUMERDES.map(toCommune('35')),
};

export const langOf = (language: string): Lang => (language.startsWith('ar') ? 'ar' : language.startsWith('fr') ? 'fr' : 'en');

/** Lower case, no accents, no Arabic vowel marks, one form of alef, ya and ta marbuta. */
export function normalize(s: string): string {
  return s
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f\u064B-\u065F\u0670]/g, '')
    .replace(/[أإآ]/g, 'ا')
    .replace(/ى/g, 'ي')
    .replace(/ة/g, 'ه')
    .trim();
}

export function matchSpecialties(term: string, lang: Lang) {
  const q = normalize(term);
  return SPECIALTIES.filter((s) => !q || [...Object.values(s.label), ...s.synonyms].some((x) => normalize(x).includes(q))).map((s) => ({
    kind: s.kind,
    code: s.code,
    label: s.label[lang],
    specialtyCode: s.code,
  }));
}
