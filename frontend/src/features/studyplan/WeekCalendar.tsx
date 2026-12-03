import { useState } from "react";
import type { StudyPlanDto } from "@/lib/api";
import { ChevronLeft, ChevronRight } from "@/components/icons";
import { planDays, startOfWeek, timeLabel, windowState } from "./planWindow";

const DAY_NAMES = ["Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz"];

/** Ödevlerin haftalık takvimi: her plan, yapılma aralığının düştüğü günlerde görünür. */
export function WeekCalendar({ plans }: { plans: StudyPlanDto[] }) {
  const [weekStart, setWeekStart] = useState(() => startOfWeek(new Date()));
  const now = new Date();
  const days = Array.from({ length: 7 }, (_, i) => new Date(weekStart.getFullYear(), weekStart.getMonth(), weekStart.getDate() + i));
  const shift = (n: number) => setWeekStart(new Date(weekStart.getFullYear(), weekStart.getMonth(), weekStart.getDate() + 7 * n));
  const fmt = (d: Date) => d.toLocaleDateString("tr-TR", { day: "numeric", month: "long" });

  const byDay = days.map(() => [] as StudyPlanDto[]);
  for (const p of plans) for (const i of planDays(p, weekStart)) byDay[i].push(p);
  for (const list of byDay) list.sort((a, b) => (a.startsAt ?? a.endsAt).localeCompare(b.startsAt ?? b.endsAt));

  return (
    <section aria-label="Haftalık ödev takvimi" className="rounded-xl border border-slate-200 bg-white">
      <div className="flex items-center justify-between gap-2 border-b border-slate-100 px-3 py-2">
        <button type="button" onClick={() => shift(-1)} aria-label="Önceki hafta" className="tap-44 min-h-[44px] min-w-[44px] flex items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100">
          <ChevronLeft className="h-4 w-4" />
        </button>
        <div className="flex items-center gap-2 text-sm font-semibold text-slate-800">
          {fmt(days[0])} – {fmt(days[6])}
          {startOfWeek(now).getTime() !== weekStart.getTime() && (
            <button type="button" onClick={() => setWeekStart(startOfWeek(now))} className="rounded-md px-2 py-1 text-xs font-medium text-blue-700 hover:bg-blue-50">
              Bu hafta
            </button>
          )}
        </div>
        <button type="button" onClick={() => shift(1)} aria-label="Sonraki hafta" className="tap-44 min-h-[44px] min-w-[44px] flex items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100">
          <ChevronRight className="h-4 w-4" />
        </button>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-7 divide-y sm:divide-y-0 sm:divide-x divide-slate-100">
        {days.map((day, i) => {
          const isToday = day.toDateString() === now.toDateString();
          return (
            <div key={i} className={`min-h-[96px] p-2 space-y-1.5 ${isToday ? "bg-blue-50/50" : ""}`}>
              <div className={`text-xs font-semibold ${isToday ? "text-blue-700" : "text-slate-500"}`}>
                {DAY_NAMES[i]} {day.getDate()}
              </div>
              {byDay[i].map(p => {
                const done = p.items.length > 0 && p.items.every(it => it.completedAt);
                const state = windowState(p, now);
                const tone = done
                  ? "border-emerald-200 bg-emerald-50 text-emerald-800"
                  : state === "closed" ? "border-rose-200 bg-rose-50 text-rose-800"
                  : state === "upcoming" ? "border-slate-200 bg-slate-50 text-slate-600"
                  : "border-blue-200 bg-blue-50 text-blue-800";
                const topics = p.items.map(it => it.topicName);
                return (
                  <div key={p.id} className={`rounded-md border px-2 py-1.5 text-xs ${tone}`} title={topics.join(", ")}>
                    <div className="font-semibold">{timeLabel(p)}</div>
                    <div className="truncate">{topics[0]}{topics.length > 1 ? ` +${topics.length - 1}` : ""}</div>
                    <div className="opacity-80">{p.items.filter(it => it.completedAt).length}/{p.items.length} tamam</div>
                  </div>
                );
              })}
            </div>
          );
        })}
      </div>
    </section>
  );
}
