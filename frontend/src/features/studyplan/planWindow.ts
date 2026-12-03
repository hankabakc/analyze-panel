// Ödev yapılma aralığı: üç kip de sunucuda tek [startsAt, endsAt] aralığına iner.
// Tarih ve saatler tarayıcının yerel saatiyle girilir, sunucuya UTC (ISO) gider.
import type { StudyPlanDto } from "@/lib/api";

export type PlanMode = "UNTIL" | "RANGE" | "SLOT";

export interface PlanWindowInput {
  mode: PlanMode;
  startDate: string; // YYYY-MM-DD (RANGE)
  endDate: string;   // YYYY-MM-DD (UNTIL, RANGE)
  date: string;      // YYYY-MM-DD (SLOT)
  startTime: string; // HH:MM (SLOT)
  endTime: string;   // HH:MM (SLOT)
}

type Window = Pick<StudyPlanDto, "startsAt" | "endsAt">;

const local = (date: string, time: string) => new Date(`${date}T${time}`);

export function buildWindow(i: PlanWindowInput): { startsAt: Date | null; endsAt: Date } {
  if (i.mode === "UNTIL") return { startsAt: null, endsAt: local(i.endDate, "23:59:59") };
  if (i.mode === "RANGE") return { startsAt: local(i.startDate, "00:00:00"), endsAt: local(i.endDate, "23:59:59") };
  return { startsAt: local(i.date, i.startTime), endsAt: local(i.date, i.endTime) };
}

/** Form hatası; geçerliyse null. Asıl kontrol sunucudadır. */
export function validateWindow(i: PlanWindowInput, now = new Date()): string | null {
  const needed = i.mode === "UNTIL" ? [i.endDate] : i.mode === "RANGE" ? [i.startDate, i.endDate] : [i.date, i.startTime, i.endTime];
  if (needed.some(v => !v)) return "Lütfen tarih ve saat alanlarını doldurunuz.";
  const { startsAt, endsAt } = buildWindow(i);
  if (startsAt && startsAt >= endsAt) return "Başlangıç, bitişten önce olmalıdır.";
  if (endsAt <= now) return "Bitiş zamanı geçmişte olamaz.";
  return null;
}

export function windowState(p: Window, now = new Date()): "upcoming" | "open" | "closed" {
  if (p.startsAt && now < new Date(p.startsAt)) return "upcoming";
  return now > new Date(p.endsAt) ? "closed" : "open";
}

const dayFmt = (d: Date) => d.toLocaleDateString("tr-TR", { day: "numeric", month: "long" });
const timeFmt = (d: Date) => d.toLocaleTimeString("tr-TR", { hour: "2-digit", minute: "2-digit" });
const sameDay = (a: Date, b: Date) => a.toDateString() === b.toDateString();
const isDayStart = (d: Date) => d.getHours() === 0 && d.getMinutes() === 0;
const isDayEnd = (d: Date) => d.getHours() === 23 && d.getMinutes() === 59;

/** Kısa saat etiketi: takvim hücresinde günün içindeki yer. */
export function timeLabel(p: Window): string {
  const end = new Date(p.endsAt);
  if (!p.startsAt) return isDayEnd(end) ? "Son gün" : `Son ${timeFmt(end)}`;
  const start = new Date(p.startsAt);
  if (sameDay(start, end)) return isDayStart(start) && isDayEnd(end) ? "Gün boyu" : `${timeFmt(start)}–${timeFmt(end)}`;
  return `${dayFmt(start)} – ${dayFmt(end)}`;
}

/** Tam etiket: "8 Aralık'a kadar", "3 – 8 Aralık", "8 Aralık · 19:00–20:00". */
export function windowLabel(p: Window): string {
  const end = new Date(p.endsAt);
  const endText = isDayEnd(end) ? dayFmt(end) : `${dayFmt(end)} ${timeFmt(end)}`;
  if (!p.startsAt) return `Son: ${endText}`;
  const start = new Date(p.startsAt);
  if (sameDay(start, end)) {
    return isDayStart(start) && isDayEnd(end) ? dayFmt(end) : `${dayFmt(end)} · ${timeFmt(start)}–${timeFmt(end)}`;
  }
  const startText = isDayStart(start) ? dayFmt(start) : `${dayFmt(start)} ${timeFmt(start)}`;
  return `${startText} – ${endText}`;
}

export function startOfWeek(d: Date): Date {
  const s = new Date(d.getFullYear(), d.getMonth(), d.getDate());
  s.setDate(s.getDate() - ((s.getDay() + 6) % 7)); // pazartesi
  return s;
}

/** Plan, rangeStart'tan başlayan dayCount günün hangilerinde görünür. Başlangıçsız plan yalnız son gününde. */
export function planDays(p: Window, rangeStart: Date, dayCount = 7): number[] {
  const end = new Date(p.endsAt);
  const start = p.startsAt ? new Date(p.startsAt) : end;
  const days: number[] = [];
  for (let i = 0; i < dayCount; i++) {
    const dayStart = new Date(rangeStart.getFullYear(), rangeStart.getMonth(), rangeStart.getDate() + i);
    const dayEnd = new Date(dayStart.getFullYear(), dayStart.getMonth(), dayStart.getDate() + 1);
    if (start < dayEnd && end >= dayStart) days.push(i);
  }
  return days;
}
