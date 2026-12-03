import { useState } from "react";
import type { StudyPlanDto } from "@/lib/api";
import { ChevronLeft, ChevronRight, Plus } from "@/components/icons";
import { planDays, startOfWeek, timeLabel, windowState } from "./planWindow";

const DAY_NAMES = ["Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz"];
const MONTH_CHIPS = 3;

type View = "week" | "month";
const addDays = (d: Date, n: number) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + n);

function tone(p: StudyPlanDto, now: Date) {
  if (p.items.length > 0 && p.items.every(it => it.completedAt)) return "border-emerald-200 bg-emerald-50 text-emerald-800";
  const state = windowState(p, now);
  if (state === "closed") return "border-rose-200 bg-rose-50 text-rose-800";
  if (state === "upcoming") return "border-slate-200 bg-slate-50 text-slate-600";
  return "border-blue-200 bg-blue-50 text-blue-800";
}

/**
 * Ödev takvimi: haftalık ya da aylık; her plan, yapılma aralığının düştüğü günlerde görünür.
 * Öğretmen ekranında ödev verme (onAddDay) ve ödev ayrıntısı (onSelectPlan) da buradan açılır.
 */
export function WeekCalendar({ plans, onAddDay, onSelectPlan, selectedPlanId }: {
  plans: StudyPlanDto[];
  onAddDay?: (day: Date) => void;
  onSelectPlan?: (planId: string) => void;
  selectedPlanId?: string | null;
}) {
  const now = new Date();
  const [view, setView] = useState<View>("week");
  // Haftada haftanın pazartesisi, ayda ayın 1'i
  const [anchor, setAnchor] = useState(() => startOfWeek(now));

  const monthStart = new Date(anchor.getFullYear(), anchor.getMonth(), 1);
  const gridStart = view === "week" ? anchor : startOfWeek(monthStart);
  const dayCount = view === "week" ? 7
    : Math.ceil(((monthStart.getDay() + 6) % 7 + new Date(anchor.getFullYear(), anchor.getMonth() + 1, 0).getDate()) / 7) * 7;
  const days = Array.from({ length: dayCount }, (_, i) => addDays(gridStart, i));

  const byDay = days.map(() => [] as StudyPlanDto[]);
  for (const p of plans) for (const i of planDays(p, gridStart, dayCount)) byDay[i].push(p);
  for (const list of byDay) list.sort((a, b) => (a.startsAt ?? a.endsAt).localeCompare(b.startsAt ?? b.endsAt));

  const current = view === "week" ? startOfWeek(now) : new Date(now.getFullYear(), now.getMonth(), 1);
  const shift = (n: number) => setAnchor(view === "week" ? addDays(anchor, 7 * n) : new Date(anchor.getFullYear(), anchor.getMonth() + n, 1));
  const switchView = (v: View) => {
    setView(v);
    // Açık aralık bugünü içeriyorsa bugüne bağlan; yoksa haftanın perşembesinin ayına / ayın ilk haftasına
    const showsToday = now >= gridStart && now < addDays(gridStart, dayCount);
    const ref = showsToday ? now : view === "week" ? addDays(anchor, 3) : anchor;
    setAnchor(v === "week" ? startOfWeek(ref) : new Date(ref.getFullYear(), ref.getMonth(), 1));
  };
  const openWeek = (day: Date) => { setView("week"); setAnchor(startOfWeek(day)); };

  const fmt = (d: Date) => d.toLocaleDateString("tr-TR", { day: "numeric", month: "long" });
  const title = view === "week"
    ? `${fmt(days[0])} – ${fmt(days[6])}`
    : monthStart.toLocaleDateString("tr-TR", { month: "long", year: "numeric" });
  const navBtn = "tap-44 min-h-[44px] min-w-[44px] flex items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100";

  return (
    <section aria-label="Ödev takvimi" className="rounded-xl border border-slate-200 bg-white">
      <div className="flex items-center justify-between gap-2 border-b border-slate-100 px-3 py-2">
        <button type="button" onClick={() => shift(-1)} aria-label={view === "week" ? "Önceki hafta" : "Önceki ay"} className={navBtn}>
          <ChevronLeft className="h-4 w-4" />
        </button>
        <div className="flex flex-wrap items-center justify-center gap-2 text-sm font-semibold text-slate-800">
          <span>{title}</span>
          {current.getTime() !== (view === "week" ? anchor : monthStart).getTime() && (
            <button type="button" onClick={() => setAnchor(current)} className="rounded-md px-2 py-1 text-xs font-medium text-blue-700 hover:bg-blue-50">
              {view === "week" ? "Bu hafta" : "Bu ay"}
            </button>
          )}
          <div role="radiogroup" aria-label="Takvim görünümü" className="flex rounded-lg border border-slate-200 p-0.5 text-xs font-medium">
            {([["week", "Hafta"], ["month", "Ay"]] as const).map(([v, label]) => (
              <button
                key={v}
                type="button"
                role="radio"
                aria-checked={view === v}
                onClick={() => view !== v && switchView(v)}
                className={`rounded-md px-2.5 py-1 ${view === v ? "bg-slate-900 text-white" : "text-slate-600 hover:bg-slate-100"}`}
              >
                {label}
              </button>
            ))}
          </div>
        </div>
        <button type="button" onClick={() => shift(1)} aria-label={view === "week" ? "Sonraki hafta" : "Sonraki ay"} className={navBtn}>
          <ChevronRight className="h-4 w-4" />
        </button>
      </div>

      {view === "week" ? (
        <div className="grid grid-cols-1 sm:grid-cols-7 divide-y sm:divide-y-0 sm:divide-x divide-slate-100">
          {days.map((day, i) => {
            const isToday = day.toDateString() === now.toDateString();
            return (
              <div key={i} className={`min-h-[96px] p-2 space-y-1.5 ${isToday ? "bg-blue-50/50" : ""}`}>
                <div className={`text-xs font-semibold ${isToday ? "text-blue-700" : "text-slate-500"}`}>
                  {DAY_NAMES[i]} {day.getDate()}
                </div>
                {byDay[i].map(p => {
                  const topics = p.items.map(it => it.topicName);
                  const Chip = onSelectPlan ? "button" : "div";
                  return (
                    <Chip key={p.id} {...(onSelectPlan ? { type: "button" as const, onClick: () => onSelectPlan(p.id), "aria-pressed": selectedPlanId === p.id } : {})}
                      className={`block w-full text-left rounded-md border px-2 py-1.5 text-xs ${tone(p, now)} ${selectedPlanId === p.id ? "ring-2 ring-slate-900" : ""}`} title={topics.join(", ")}>
                      <div className="font-semibold">{timeLabel(p)}</div>
                      <div className="truncate">{topics[0]}{topics.length > 1 ? ` +${topics.length - 1}` : ""}</div>
                      <div className="opacity-80">{p.items.filter(it => it.completedAt).length}/{p.items.length} tamam</div>
                    </Chip>
                  );
                })}
                {onAddDay && day >= addDays(now, 0) && (
                  <button type="button" onClick={() => onAddDay(day)} aria-label={`${fmt(day)} için ödev ver`}
                    className="tap-44 min-h-[44px] w-full flex items-center justify-center gap-1 rounded-md border border-dashed border-slate-300 text-xs text-slate-500 hover:border-blue-400 hover:text-blue-700 hover:bg-blue-50">
                    <Plus className="h-3.5 w-3.5" /> Ödev
                  </button>
                )}
              </div>
            );
          })}
        </div>
      ) : (
        <div>
          <div className="grid grid-cols-7 border-b border-slate-100">
            {DAY_NAMES.map(n => <div key={n} className="px-1.5 py-1 text-xs font-semibold text-slate-500">{n}</div>)}
          </div>
          <div className="grid grid-cols-7 divide-x divide-slate-100 [&>*:nth-child(n+8)]:border-t [&>*]:border-slate-100">
            {days.map((day, i) => {
              const isToday = day.toDateString() === now.toDateString();
              const inMonth = day.getMonth() === monthStart.getMonth();
              const list = byDay[i];
              return (
                <button
                  key={i}
                  type="button"
                  onClick={() => openWeek(day)}
                  aria-label={`${fmt(day)}, ${list.length} ödev. Haftayı aç`}
                  className={`min-h-[72px] p-1 text-left align-top space-y-1 hover:bg-slate-50 ${isToday ? "bg-blue-50/50" : ""} ${inMonth ? "" : "opacity-40"}`}
                >
                  <div className={`text-xs font-semibold ${isToday ? "text-blue-700" : "text-slate-500"}`}>{day.getDate()}</div>
                  {list.slice(0, MONTH_CHIPS).map(p => (
                    <div key={p.id} className={`truncate rounded border px-1 text-[11px] leading-5 ${tone(p, now)}`} title={p.items.map(it => it.topicName).join(", ")}>
                      {timeLabel(p)}
                    </div>
                  ))}
                  {list.length > MONTH_CHIPS && <div className="text-[11px] text-slate-500">+{list.length - MONTH_CHIPS} ödev</div>}
                </button>
              );
            })}
          </div>
        </div>
      )}
    </section>
  );
}
