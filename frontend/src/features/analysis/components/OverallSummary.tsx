import { Card } from "@/components/ui/card";
import type { LessonAnalysis } from "@/lib/types";

/** Gelişim dosyasının genel özeti: havuzdaki ders toplamlarından genel başarı, ders sıralaması ve en çok yanlış yapılan konular. */
export function OverallSummary({ lessons }: { lessons: LessonAnalysis[] }) {
  if (lessons.length === 0) return null;

  const total = lessons.reduce((t, l) => t + l.correct + l.wrong + l.empty, 0);
  const correct = lessons.reduce((t, l) => t + l.correct, 0);
  const byRate = [...lessons].sort((a, b) => a.successRate - b.successRate);
  const topWrong = lessons
    .flatMap(l => l.topics.filter(t => (t.wrongCount ?? 0) > 0).map(t => ({ lesson: l.lessonName, topic: t.topicName.split(" - ").pop(), wrong: t.wrongCount ?? 0 })))
    .sort((a, b) => b.wrong - a.wrong)
    .slice(0, 5);

  return (
    <Card className="rounded-xl border border-slate-200 shadow-none bg-white p-6 sm:p-8 space-y-6">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h3 className="text-lg font-semibold tracking-tight text-slate-900">Genel özet</h3>
        <p className="text-sm text-slate-500">
          Genel başarı <span className="text-2xl font-semibold text-slate-900">%{total ? Math.round(correct * 100 / total) : 0}</span>
          <span className="ml-2">({total} soruda {correct} doğru)</span>
        </p>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-8">
        <div>
          <h4 className="text-sm font-medium text-slate-700 mb-3">Derslere göre başarı</h4>
          <ul className="space-y-2.5">
            {byRate.map((l, i) => (
              <li key={l.id} className="grid grid-cols-[7rem_1fr_3rem] items-center gap-3 text-sm">
                <span className="text-slate-900 truncate">
                  {l.lessonName}
                  {i === 0 && byRate.length > 1 && <span className="block text-xs text-red-600">En zayıf</span>}
                  {i === byRate.length - 1 && byRate.length > 1 && <span className="block text-xs text-emerald-700">En güçlü</span>}
                </span>
                <span className="h-2 rounded-full bg-slate-100 overflow-hidden" aria-hidden>
                  <span className="block h-full rounded-full bg-blue-600" style={{ width: `${l.successRate}%` }} />
                </span>
                <span className="text-right font-medium text-slate-900">%{Math.round(l.successRate)}</span>
              </li>
            ))}
          </ul>
        </div>

        {topWrong.length > 0 && (
          <div>
            <h4 className="text-sm font-medium text-slate-700 mb-3">En çok yanlış yapılan konular</h4>
            <ol className="divide-y divide-slate-100 border-y border-slate-100">
              {topWrong.map((t, i) => (
                <li key={i} className="flex items-center justify-between gap-4 py-2.5 text-sm">
                  <span className="min-w-0">
                    <span className="block text-slate-900 truncate">{t.topic}</span>
                    <span className="block text-xs text-slate-500">{t.lesson}</span>
                  </span>
                  <span className="shrink-0 text-red-600 font-medium">{t.wrong} yanlış</span>
                </li>
              ))}
            </ol>
          </div>
        )}
      </div>
    </Card>
  );
}
