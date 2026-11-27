/**
 * Mock server only: bookings made in the app are kept here (this browser tab) so every screen shows exactly what the
 * visitor chose and typed. The Prism mock would answer every booking with one fixed example. Not used with the real backend.
 */
import type { components } from '../api/schema';
import { ApiError, type Problem } from '../api/errors';
import { acceptLanguage } from '../api/lang';
import { doctorDemo } from './demoDoctors';

type Appointment = components['schemas']['Appointment'];
type Status = components['schemas']['AppointmentStatus'];

type Record_ = {
  id: number;
  owner: 'guest' | 'patient';
  slug: string;
  offeringId: number;
  typeId: number | null;
  startAt: string;
  endAt: string;
  patientAddress: string | null;
  status: Status;
  attendanceConfirmedAt: string | null;
  createdAt: string;
  cancelledBy: 'PATIENT' | 'DOCTOR' | null;
  late: boolean;
  movedToId: number | null;
  phone?: string;
  email?: string | null;
};

const KEY = 'sehatii.demo.appointments';
const FIRST_ID = 9001;
const iso = (ms: number) => new Date(ms).toISOString().replace(/\.\d{3}Z$/, 'Z');
const problem = (status: number, code: string, params: Record<string, unknown> = {}) =>
  new ApiError(status, { code, params, fieldErrors: [], requestId: 'demo', status, title: code, detail: code, instance: '', type: 'about:blank' } as unknown as Problem);

function load(): Record_[] {
  try {
    return JSON.parse(sessionStorage.getItem(KEY) ?? '[]') as Record_[];
  } catch {
    return [];
  }
}
function save(rows: Record_[]) {
  try {
    sessionStorage.setItem(KEY, JSON.stringify(rows));
  } catch {
    /* storage may be unavailable; the app still works for this page view */
  }
}

export const isDemoId = (id: number) => id >= FIRST_ID;

function build(r: Record_): Appointment | undefined {
  const d = doctorDemo(r.slug, acceptLanguage());
  const offering = d?.offerings.find((o) => o.id === r.offeringId);
  if (!d || !offering) return undefined;
  const type = r.typeId != null ? d.consultationTypes.find((c) => c.id === r.typeId) : undefined;
  const price = type ? (type.prices.find((p) => p.offeringId === r.offeringId)?.amount ?? null) : offering.price;
  const started = Date.parse(r.startAt) <= Date.now();
  const live = r.status === 'CONFIRMED';
  const moved = r.movedToId ? load().find((x) => x.id === r.movedToId) : undefined;
  return {
    id: r.id,
    status: r.status,
    startAt: r.startAt,
    endAt: r.endAt,
    doctor: { slug: d.card.slug, firstName: d.card.firstName, familyName: d.card.familyName, specialtyLabel: d.card.specialtyLabel, photoUrl: null, publicPhone: '0550123456' },
    offering: { id: offering.id, type: offering.type, address: offering.address },
    consultationType: type ? { id: type.id, name: type.name, durationMinutes: type.durationMinutes, price } : null,
    patientAddress: r.patientAddress,
    attendanceConfirmedAt: r.attendanceConfirmedAt,
    allowedActions: {
      cancel: live && !started,
      reschedule: live && !started && offering.modificationPolicy === 'FREE',
      confirmAttendance: live && !started && !r.attendanceConfirmedAt,
    },
    blockedReasons: {
      cancel: live && started ? 'STARTED' : null,
      reschedule: live && started ? 'STARTED' : null,
      confirmAttendance: null,
    },
    lateIfCancelledNow: Date.parse(r.startAt) - Date.now() < offering.cancellationWindowHours * 3_600_000,
    cancellationWindowHours: offering.cancellationWindowHours,
    modificationPolicy: offering.modificationPolicy,
    cancellation: r.cancelledBy
      ? { by: r.cancelledBy, reasonKind: moved ? 'RESCHEDULED' : 'NONE', reason: null, late: r.late, movedTo: moved ? { id: moved.id, startAt: moved.startAt, endAt: moved.endAt } : null }
      : null,
    createdAt: r.createdAt,
  } as unknown as Appointment;
}

export type CreateInput = {
  owner: 'guest' | 'patient';
  slug: string;
  offeringId: number;
  typeId: number | null;
  startAt: string;
  patientAddress: string | null;
  phone?: string;
  email?: string | null;
};

function insert(input: CreateInput): Record_ {
  const d = doctorDemo(input.slug, 'en');
  const offering = d?.offerings.find((o) => o.id === input.offeringId);
  const type = input.typeId != null ? d?.consultationTypes.find((c) => c.id === input.typeId) : undefined;
  const minutes = type?.durationMinutes ?? offering?.slotLengthMinutes ?? 30;
  const rows = load();
  const row: Record_ = {
    id: Math.max(FIRST_ID - 1, ...rows.map((x) => x.id)) + 1,
    owner: input.owner, slug: input.slug, offeringId: input.offeringId, typeId: input.typeId,
    startAt: input.startAt, endAt: iso(Date.parse(input.startAt) + minutes * 60_000), patientAddress: input.patientAddress,
    status: 'CONFIRMED', attendanceConfirmedAt: null, createdAt: iso(Date.now()), cancelledBy: null, late: false, movedToId: null,
    phone: input.phone, email: input.email ?? null,
  };
  save([...rows, row]);
  return row;
}

export function createDemoBooking(input: CreateInput) {
  const row = insert(input);
  const a = build(row)!;
  const maskEmail = (e: string) => e.replace(/^(.).*(@.*)$/, '$1•••$2');
  return {
    appointment: a,
    // The doctor allows text messages, so a visitor without an email gets the confirmation by SMS.
    channelsUsed: input.owner === 'guest' ? (input.email ? ['EMAIL', 'SMS'] : ['SMS']) : input.email ? ['IN_APP', 'EMAIL'] : ['IN_APP'],
    manageUrl: `https://sehatii.app/m#t=demo-token-${row.id}`,
    maskedEmail: input.email ? maskEmail(input.email) : null,
    sessionExpiresAt: iso(Date.now() + 3_600_000),
  };
}

export const getDemoAppointment = (id: number) => {
  const r = load().find((x) => x.id === id);
  if (!r) throw problem(404, 'NOT_FOUND');
  return build(r)!;
};

export const demoOfferingOf = (id: number) => load().find((x) => x.id === id)?.offeringId;

export function listDemoAppointments(page: number, size: number) {
  // The mock lists every booking made in this tab, cancelled ones too (the real server lists upcoming ones only).
  const rows = load().sort((a, b) => a.startAt.localeCompare(b.startAt));
  const items = rows.slice((page - 1) * size, page * size).map((r) => {
    const a = build(r)!;
    return {
      id: a.id, status: a.status, startAt: a.startAt, endAt: a.endAt,
      doctor: { slug: a.doctor.slug, firstName: a.doctor.firstName, familyName: a.doctor.familyName },
      offering: { type: a.offering.type, locationLine: { kind: a.offering.type === 'VIDEO' ? 'VIDEO' : 'COMMUNE', label: a.offering.address?.commune.label ?? null } },
      attendanceConfirmedAt: a.attendanceConfirmedAt,
    };
  });
  return { items, page, size, totalItems: rows.length, totalPages: Math.ceil(rows.length / size) };
}

function mutate(id: number, fn: (r: Record_) => void): Appointment {
  const rows = load();
  const r = rows.find((x) => x.id === id);
  if (!r) throw problem(404, 'NOT_FOUND');
  if (r.status !== 'CONFIRMED') throw problem(409, 'INVALID_STATE_TRANSITION');
  if (Date.parse(r.startAt) <= Date.now()) throw problem(409, 'APPOINTMENT_STARTED');
  fn(r);
  save(rows);
  return build(r)!;
}

export const cancelDemo = (id: number) =>
  mutate(id, (r) => {
    const a = build(r)!;
    r.status = 'CANCELLED_BY_PATIENT';
    r.cancelledBy = 'PATIENT';
    r.late = a.lateIfCancelledNow;
  });

export const confirmDemo = (id: number) => mutate(id, (r) => { r.attendanceConfirmedAt = iso(Date.now()); });

export function rescheduleDemo(id: number, startAt: string) {
  const old = load().find((x) => x.id === id);
  if (!old) throw problem(404, 'NOT_FOUND');
  mutate(id, () => {});
  const fresh = insert({ owner: old.owner, slug: old.slug, offeringId: old.offeringId, typeId: old.typeId, startAt, patientAddress: old.patientAddress, phone: old.phone, email: old.email });
  const rows = load();
  const o = rows.find((x) => x.id === id)!;
  o.status = 'CANCELLED_BY_PATIENT';
  o.cancelledBy = 'PATIENT';
  o.movedToId = fresh.id;
  save(rows);
  return { appointment: build(fresh)!, previousAppointmentId: id, manageUrl: `https://sehatii.app/m#t=demo-token-${fresh.id}`, sessionExpiresAt: iso(Date.now() + 3_600_000) };
}

// ---- guest codes (any six digits are accepted; 000000 shows the wrong-code message) ----
export const demoOtpStart = (phone: string) => ({
  challengeId: 'demo-challenge',
  maskedPhone: phone,
  expiresAt: iso(Date.now() + 5 * 60_000),
  resendAvailableAt: iso(Date.now() + 60_000),
});

export function demoOtpVerify(code: string) {
  if (code === '000000') throw problem(400, 'OTP_INVALID', { attemptsLeft: 2 });
  return { otpProof: 'demo-proof', expiresAt: iso(Date.now() + 10 * 60_000) };
}

export const isDemoToken = (t: string) => t.startsWith('demo-token-');
export const demoIdOfToken = (t: string) => Number(t.replace('demo-token-', ''));
