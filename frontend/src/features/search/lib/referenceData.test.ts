import { COMMUNES, matchSpecialties } from './referenceData';

describe('local reference data', () => {
  it('has every commune of Algiers and Boumerdès', () => {
    expect(COMMUNES['16']).toHaveLength(57);
    expect(COMMUNES['35']).toHaveLength(32);
    expect(new Set([...COMMUNES['16'], ...COMMUNES['35']].map((c) => c.code)).size).toBe(89);
  });
  it('finds Dentistry and General medicine in each language', () => {
    expect(matchSpecialties('dent', 'en')[0].label).toBe('Dentistry');
    expect(matchSpecialties('أسنان', 'ar')[0].label).toBe('طب الأسنان');
    expect(matchSpecialties('généraliste', 'fr')[0].label).toBe('Médecine générale');
    expect(matchSpecialties('', 'fr')).toHaveLength(2);
  });
});
