import { availabilityDemo, doctorDemo, searchDemo, slotsDemo } from './demoDoctors';

const base = { visitType: 'IN_PERSON' as const, sort: 'EARLIEST' as const, page: 1, size: 50 };

describe('demo doctors (mock server only)', () => {
  it('a dentistry search shows dentists only, and general medicine shows GPs only', () => {
    const dent = searchDemo({ ...base, specialtyCode: 'DENTISTRY' }, 'en');
    expect(dent.items.length).toBeGreaterThanOrEqual(5);
    expect(dent.items.every((r) => r.doctor.specialtyLabel === 'Dentistry')).toBe(true);
    const gp = searchDemo({ ...base, specialtyCode: 'GENERAL_MEDICINE' }, 'fr');
    expect(gp.items.every((r) => r.doctor.specialtyLabel === 'Médecine générale')).toBe(true);
  });
  it('filters by wilaya', () => {
    const r = searchDemo({ ...base, specialtyCode: 'DENTISTRY', wilayaCode: '35' }, 'en');
    expect(r.items.length).toBeGreaterThan(0);
    expect(r.items.every((x) => x.offerings[0].locationLine.label)).toBe(true);
  });
  it('has future times that can be picked', () => {
    const d = doctorDemo('amel-benali', 'en')!;
    const off = d.offerings[0].id;
    const days = availabilityDemo(off, null, new Date().toISOString().slice(0, 10), '2099-01-01').days.filter((x) => x.count > 0);
    expect(days.length).toBeGreaterThan(5);
    expect(slotsDemo(off, null, days[0].date).items.length).toBe(days[0].count);
  });
});
