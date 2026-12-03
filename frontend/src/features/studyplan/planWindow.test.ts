import { describe, expect, it } from "vitest";
import { buildWindow, planDays, startOfWeek, validateWindow, windowLabel, windowState, type PlanWindowInput } from "./planWindow";

const base: PlanWindowInput = { mode: "UNTIL", startDate: "", endDate: "", date: "", startTime: "", endTime: "" };
const iso = (s: string) => new Date(s).toISOString();

describe("planWindow", () => {
  it("üç kip doğru aralığa iner", () => {
    expect(buildWindow({ ...base, endDate: "2026-12-08" })).toEqual({ startsAt: null, endsAt: new Date("2026-12-08T23:59:59") });
    expect(buildWindow({ ...base, mode: "RANGE", startDate: "2026-12-03", endDate: "2026-12-05" }).startsAt).toEqual(new Date("2026-12-03T00:00:00"));
    const slot = buildWindow({ ...base, mode: "SLOT", date: "2026-12-08", startTime: "19:00", endTime: "20:00" });
    expect(slot).toEqual({ startsAt: new Date("2026-12-08T19:00"), endsAt: new Date("2026-12-08T20:00") });
  });

  it("hatalı aralığı yakalar", () => {
    const now = new Date("2026-12-03T12:00");
    expect(validateWindow({ ...base, mode: "SLOT", date: "2026-12-08", startTime: "20:00", endTime: "19:00" }, now)).toMatch(/önce/);
    expect(validateWindow({ ...base, endDate: "2026-12-01" }, now)).toMatch(/geçmişte/);
    expect(validateWindow({ ...base, endDate: "2026-12-03" }, now)).toBeNull();
    expect(validateWindow({ ...base, mode: "RANGE", endDate: "2026-12-05" }, now)).toMatch(/doldur/);
  });

  it("durum ve etiket", () => {
    const p = { startsAt: iso("2026-12-08T19:00"), endsAt: iso("2026-12-08T20:00") };
    expect(windowState(p, new Date("2026-12-08T18:59"))).toBe("upcoming");
    expect(windowState(p, new Date("2026-12-08T19:30"))).toBe("open");
    expect(windowState(p, new Date("2026-12-08T20:01"))).toBe("closed");
    expect(windowLabel(p)).toBe("8 Aralık · 19:00–20:00");
    expect(windowLabel({ startsAt: null, endsAt: iso("2026-12-08T23:59:59") })).toBe("Son: 8 Aralık");
  });

  it("haftanın günlerine yerleşir", () => {
    const week = startOfWeek(new Date("2026-12-03T10:00")); // perşembe → pazartesi 30 Kasım
    expect(week).toEqual(new Date("2026-11-30T00:00"));
    expect(planDays({ startsAt: null, endsAt: iso("2026-12-03T23:59:59") }, week)).toEqual([3]);
    expect(planDays({ startsAt: iso("2026-11-28T00:00"), endsAt: iso("2026-12-01T23:59:59") }, week)).toEqual([0, 1]);
    expect(planDays({ startsAt: null, endsAt: iso("2026-12-08T23:59:59") }, week)).toEqual([]);
    expect(planDays({ startsAt: null, endsAt: iso("2026-12-08T23:59:59") }, week, 42)).toEqual([8]);
  });
});
