import type { AnalysisReportSummary, ExamRow } from "@/lib/types";

const fmt = (v: number) => v.toLocaleString("tr-TR", { minimumFractionDigits: 1, maximumFractionDigits: 1 });

/** Karne sıra numarası: öğrencinin karneleri yüklenme sırasıyla 1'den numaralanır. */
export function karneNumbers(reports: AnalysisReportSummary[]) {
  const sorted = [...reports].sort((a, b) => a.processedAt.localeCompare(b.processedAt));
  return Object.fromEntries(sorted.map((r, i) => [r.id, i + 1])) as Record<string, number>;
}

/** Öğrencinin denemeleri, en yenisi önce; her satır kaynak karnesine gider. */
export function ExamsTable({ exams, karneNo, onOpenReport }: {
  exams: ExamRow[];
  karneNo: Record<string, number>;
  onOpenReport: (reportId: string) => void;
}) {
  if (exams.length === 0) {
    return <p className="text-center py-12 text-sm text-slate-400 border-2 border-dashed border-slate-100 rounded-xl px-4">Onaylanmış deneme yok. Karne onaylanınca denemeleri burada görünür.</p>;
  }
  return (
    <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
      <table className="w-full min-w-[560px] text-left text-sm">
        <thead>
          <tr className="bg-slate-50 border-b border-slate-200 text-xs text-slate-500">
            <th className="px-4 py-3 font-semibold">Tarih</th>
            <th className="px-4 py-3 font-semibold">Deneme</th>
            <th className="px-4 py-3 font-semibold text-right">Net</th>
            <th className="px-4 py-3 font-semibold text-right">Değişim</th>
            <th className="px-4 py-3 font-semibold text-right">Karne</th>
          </tr>
        </thead>
        <tbody>
          {exams.map((e, i) => (
            <tr key={`${e.reportId}-${i}`} className="border-b border-slate-100 last:border-0">
              <td className="px-4 py-3 text-slate-500 whitespace-nowrap tabular-nums">{e.date ?? "–"}</td>
              <td className="px-4 py-3 font-medium text-slate-900" title={e.rawName}>{e.name}</td>
              <td className="px-4 py-3 text-right font-semibold text-slate-900 tabular-nums">{e.score == null ? "–" : fmt(e.score)}</td>
              <td className={`px-4 py-3 text-right tabular-nums ${e.change == null ? "text-slate-400" : e.change > 0 ? "text-emerald-700" : e.change < 0 ? "text-red-600" : "text-slate-500"}`}>
                {e.change == null ? "–" : `${e.change > 0 ? "+" : e.change < 0 ? "−" : ""}${fmt(Math.abs(e.change))}`}
              </td>
              <td className="px-2 py-1 text-right">
                <button onClick={() => onOpenReport(e.reportId)} className="tap-44 min-h-[44px] px-2 text-blue-600 hover:text-blue-800 whitespace-nowrap">
                  Karne {karneNo[e.reportId] ?? ""}
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
