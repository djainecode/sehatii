import { Alert, Button, Card, Container, Group, Loader, Select, SimpleGrid, Stack, Text, Title } from '@mantine/core';
import { useQuery } from '@tanstack/react-query';
import { useEffect, useMemo, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../../../shared/api/client';
import i18n from '../../../shared/i18n/i18n';

const today = () => new Intl.DateTimeFormat('en-CA', { timeZone: 'Africa/Algiers' }).format(new Date());
const displayTime = (value: string) => new Intl.DateTimeFormat(i18n.language, { timeStyle: 'short', timeZone: 'Africa/Algiers' }).format(new Date(value));

export function DoctorPage() {
  const { slug = '' } = useParams();
  const [offeringId, setOfferingId] = useState<number | null>(null);
  const [typeId, setTypeId] = useState<number | null>(null);
  const [date, setDate] = useState(today());
  const doctor = useQuery({ queryKey: ['doctor', slug, i18n.language], queryFn: async () => {
    const result = await api.GET('/api/v1/doctors/{slug}', { params: { path: { slug }, header: { 'Accept-Language': i18n.language as 'ar' | 'fr' | 'en' } } });
    if (result.response.status === 404) return null;
    if (!result.response.ok) throw new Error('Unable to load doctor');
    return result.data;
  }});
  const bookableOfferings = useMemo(() => doctor.data?.offerings.filter((offering) => offering.bookable) ?? [], [doctor.data]);
  useEffect(() => { if (!offeringId && bookableOfferings[0]) setOfferingId(bookableOfferings[0].id); }, [offeringId, bookableOfferings]);
  useEffect(() => { if (typeId === null && doctor.data?.consultationTypes[0]) setTypeId(doctor.data.consultationTypes[0].id); }, [typeId, doctor.data]);
  const slots = useQuery({ enabled: Boolean(offeringId), queryKey: ['doctor-slots', slug, offeringId, typeId, date], queryFn: async () => {
    const result = await api.GET('/api/v1/doctors/{slug}/slots', { params: { path: { slug }, query: { offeringId: offeringId!, date, ...(typeId ? { consultationTypeId: typeId } : {}) } } });
    if (!result.response.ok) throw new Error('Unable to load availability');
    return result.data;
  }});

  if (doctor.isLoading) return <Container py="xl"><Loader /></Container>;
  if (doctor.data === null) return <Container py="xl"><Alert color="yellow" title="Doctor not found">This doctor is unavailable.</Alert><Button component={Link} to="/search" mt="md">Back to search</Button></Container>;
  if (doctor.error || !doctor.data) return <Container py="xl"><Alert color="red">The doctor page is unavailable. Please try again.</Alert></Container>;
  const { card } = doctor.data;
  return <Container size="lg" py="xl"><Stack gap="lg">
    <Button component={Link} to="/search" variant="subtle" w="fit-content">Back to search</Button>
    <div><Title order={1}>{card.firstName} {card.familyName}</Title><Text>{card.specialtyLabel}</Text><Text c="dimmed">{card.locationLine.label}</Text></div>
    {doctor.data.bio && <Card withBorder><Text>{doctor.data.bio.text}</Text></Card>}
    <SimpleGrid cols={{ base: 1, sm: 2 }}>{doctor.data.offerings.map((offering) => <Card key={offering.id} withBorder><Stack gap="xs"><Title order={3}>{offering.type.replace('_', ' ')}</Title><Text size="sm">{offering.address?.line ?? offering.coverageAreas?.map((area) => area.wilaya.label).join(', ') ?? 'Remote consultation'}</Text><Text size="sm">{offering.bookable ? 'Book online' : 'Contact the doctor to book'}</Text></Stack></Card>)}</SimpleGrid>
    {bookableOfferings.length > 0 && <Card withBorder><Stack><Title order={2}>Choose a time</Title>
      <Group align="end"><Select label="Location" value={offeringId?.toString() ?? null} onChange={(value) => setOfferingId(value ? Number(value) : null)} data={bookableOfferings.map((offering) => ({ value: String(offering.id), label: offering.type.replace('_', ' ') }))} />
      {doctor.data.consultationTypes.length > 0 && <Select label="Consultation type" value={typeId?.toString() ?? null} onChange={(value) => setTypeId(value ? Number(value) : null)} data={doctor.data.consultationTypes.map((type) => ({ value: String(type.id), label: `${type.name} (${type.durationMinutes} min)` }))} />}
      <input aria-label="Date" type="date" min={today()} value={date} onChange={(event) => setDate(event.currentTarget.value)} /></Group>
      {slots.isLoading && <Loader size="sm" />}{slots.error && <Alert color="red">Availability could not be loaded.</Alert>}
      {slots.data?.items.length === 0 && <Text c="dimmed">No available times on this day.</Text>}
      <Group>{slots.data?.items.map((slot) => <Button key={slot.startAt} variant="light">{displayTime(slot.startAt)}</Button>)}</Group>
    </Stack></Card>}
  </Stack></Container>;
}
