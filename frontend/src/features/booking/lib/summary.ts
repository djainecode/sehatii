import type { PublicDoctor } from '../api/doctor';
import type { SummaryData } from '../../appointments/components/AppointmentSummary';

/** The booking summary before the appointment exists: the doctor read, the chosen offering and type, and the slot. */
export function summaryFromDoctor(
  d: PublicDoctor,
  offeringId: number,
  typeId: number | null,
  startAt: string,
  patientAddress?: string | null,
): SummaryData | null {
  const offering = d.offerings.find((o) => o.id === offeringId);
  if (!offering) return null;
  const type = typeId != null ? d.consultationTypes.find((c) => c.id === typeId) : undefined;
  const minutes = type?.durationMinutes ?? offering.slotLengthMinutes;
  const endAt = new Date(Date.parse(startAt) + minutes * 60_000).toISOString().replace(/\.\d{3}Z$/, 'Z');
  const price = type ? (type.prices.find((p) => p.offeringId === offeringId)?.amount ?? null) : offering.price;
  return {
    doctor: { firstName: d.card.firstName, familyName: d.card.familyName, specialtyLabel: d.card.specialtyLabel, photoUrl: d.card.photoUrl },
    offering: { type: offering.type, address: offering.address },
    startAt,
    endAt,
    consultationType: type ? { name: type.name, durationMinutes: type.durationMinutes, price } : null,
    patientAddress,
  };
}

/** The choice in the address: ?offering=&type=&start= (UTC instant). */
export type Choice = { offeringId: number | null; typeId: number | null; start: string | null };

export function readChoice(sp: URLSearchParams): Choice {
  const num = (k: string) => (sp.get(k) && /^\d+$/.test(sp.get(k)!) ? Number(sp.get(k)) : null);
  const start = sp.get('start');
  return {
    offeringId: num('offering'),
    typeId: num('type'),
    start: start && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/.test(start) && Date.parse(start) > Date.now() ? start : null,
  };
}

export function choiceSearch(c: Choice, extra: Record<string, string> = {}): string {
  const sp = new URLSearchParams(extra);
  if (c.offeringId != null) sp.set('offering', String(c.offeringId));
  if (c.typeId != null) sp.set('type', String(c.typeId));
  if (c.start) sp.set('start', c.start);
  return `?${sp.toString()}`;
}
