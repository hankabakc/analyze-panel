import type { PriorityTopic } from "@/lib/types";

/**
 * PriorityTopics: Öğrencinin önce çalışması gereken konuları, kanıtıyla birlikte sıralar (T-023).
 *
 * <p>Tasarım kararı: bu liste eskiden sunucudan gelen düz metin bloğu olarak basılıyordu
 * ("Mentor Tavsiyeleri"). Oysa içeriği aritmetik — ders, konu, soru sayısı, doğru sayısı.
 * Metin hâlinde öğretmen "hangisi daha acil" sorusunu okuyarak çözmek zorundaydı.</p>
 *
 * <p>Numaralandırma burada süs değil: liste gerçek bir öncelik sırasıdır, sıra bilgi taşır.</p>
 *
 * <p>Her satırın barı <b>soru sayısı kadar uzundur</b>. Yüzde tek başına yanıltıcıdır:
 * 2 soruda 1 doğru da %50'dir, 10 soruda 5 doğru da. İkincisi beş kat fazla net kaybettirir
 * ve bar bunu tek bakışta gösterir.</p>
 *
 * <p>Erişilebilirlik (IST-02 §3.3): doğru/yanlış/boş ayrımı yalnızca renge bırakılmaz;
 * her segmentin sayısı ayrıca yazıyla verilir. Renkler CVD doğrulayıcısından geçirilmiştir
 * (doğru↔yanlış ayrımı ΔE 17.1, deuteranopi altında ayırt edilebilir).</p>
 */

/** Doğrulanmış durum renkleri — kırmızı/yeşil çakışmasını önlemek için doğru cyan'dır. */
const RENK = {
  dogru: "#0891b2",
  yanlis: "#be123c",
  bos: "#94a3b8",
} as const;

interface PriorityTopicsProps {
  topics: PriorityTopic[];
  /** Satıra tıklandığında o konunun ders listesindeki kartına atlar. */
  onSelect?: (lessonName: string, topicName: string) => void;
  /**
   * Ortada gösterilecek analiz verisi var mı? Boş liste iki farklı şey anlatabilir:
   * "veri var, eksik konu yok" ile "hiç veri yok". İkisine aynı mesajı vermek
   * kullanıcıya yalan söyler (T-025 denetiminde çıktı: gelişim dosyasında onaylı
   * rapor yokken ekran "her konuda tam başarı var" diyordu).
   */
  hasData?: boolean;
}

export function PriorityTopics({ topics, onSelect, hasData = true }: PriorityTopicsProps) {
  if (!topics || topics.length === 0) {
    return (
      <div className="rounded-[2rem] bg-slate-50 border border-slate-100 p-10 text-center">
        <p className="text-sm font-black text-slate-700">
          {hasData ? "Eksik konu çıkmadı." : "Gösterilecek analiz yok."}
        </p>
        <p className="text-[11px] font-bold text-slate-400 mt-2">
          {hasData
            ? "Bu karnede her konuda tam başarı var. Bir sonraki denemeye geçebilirsiniz."
            : "Onaylanmış bir karne olduğunda öncelikli konular burada sıralanır."}
        </p>
      </div>
    );
  }

  // Barlar birbiriyle karşılaştırılabilir olsun diye en geniş konu ölçek referansıdır.
  const enFazlaSoru = Math.max(...topics.map((t) => t.totalQuestions));

  return (
    <div className="space-y-3">
      <ol className="space-y-3">
        {topics.map((t, i) => {
          const oran = Math.round(t.successRate);
          const genislik = (t.totalQuestions / enFazlaSoru) * 100;
          return (
            <li key={`${t.lessonName}-${t.topicName}`}>
             <button
              type="button"
              onClick={() => onSelect?.(t.lessonName, t.topicName)}
              disabled={!onSelect}
              className="w-full text-left rounded-[1.75rem] bg-white border border-slate-100 enabled:hover:border-cyan-500 enabled:cursor-pointer transition-colors p-5 flex items-start gap-5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan-500 focus-visible:ring-offset-2"
             >
              {/* Sıra numarası: liste gerçek bir öncelik sırası olduğu için bilgi taşır */}
              <span
                aria-hidden="true"
                className="shrink-0 w-9 h-9 rounded-xl bg-slate-900 text-white flex items-center justify-center text-xs font-black tabular-nums"
              >
                {i + 1}
              </span>

              <div className="min-w-0 flex-1 space-y-2.5">
                <div className="flex items-start justify-between gap-4">
                  <div className="min-w-0 space-y-1">
                    <p className="text-[9px] font-black uppercase tracking-[0.2em] text-slate-400 truncate">
                      {t.lessonName}
                    </p>
                    <div className="flex flex-wrap items-center gap-2">
                      <p className="font-black text-sm text-slate-900 leading-snug">{t.topicName}</p>
                      {t.chronic && (
                        <span className="inline-flex items-center px-2 py-0.5 rounded-md text-[10px] font-black uppercase tracking-wider bg-rose-50 text-rose-700 border border-rose-200">
                          Son 2 denemede de yanlış
                        </span>
                      )}
                    </div>
                  </div>
                  <div className="shrink-0 text-right space-y-0.5">
                    <span className="block text-sm font-black tabular-nums text-slate-900">%{oran}</span>
                    <span className="block text-[11px] font-black tabular-nums text-rose-600">
                      ≈{t.lostPoints != null ? t.lostPoints.toFixed(1) : ((t.totalQuestions - t.correctCount) * 4.44).toFixed(1)} puan
                    </span>
                  </div>
                </div>

                {/* Kanıt barı: uzunluk = soru sayısı, segmentler = doğru / yanlış / boş */}
                <div className="flex items-center gap-3">
                  <div className="flex-1 min-w-0">
                    <div
                      className="flex h-2.5 rounded-full overflow-hidden bg-slate-50"
                      style={{ width: `${genislik}%` }}
                      role="img"
                      aria-label={`${t.totalQuestions} soru: ${t.correctCount} doğru, ${t.wrongCount} yanlış, ${t.emptyCount} boş`}
                    >
                      {t.correctCount > 0 && (
                        <span style={{ flex: t.correctCount, background: RENK.dogru }} />
                      )}
                      {t.wrongCount > 0 && (
                        <span
                          style={{ flex: t.wrongCount, background: RENK.yanlis, marginLeft: 2 }}
                        />
                      )}
                      {t.emptyCount > 0 && (
                        <span style={{ flex: t.emptyCount, background: RENK.bos, marginLeft: 2 }} />
                      )}
                    </div>
                  </div>
                  <p className="shrink-0 text-[10px] font-bold text-slate-500 tabular-nums">
                    {t.totalQuestions} soruda {t.correctCount} doğru
                  </p>
                </div>
              </div>
             </button>
            </li>
          );
        })}
      </ol>

      {/* Renk tek taşıyıcı değil: her segmentin sayısı satır içinde ayrıca yazılı */}
      <div className="flex flex-wrap items-center gap-x-5 gap-y-2 pt-1 pl-1">
        {[
          { ad: "Doğru", renk: RENK.dogru },
          { ad: "Yanlış", renk: RENK.yanlis },
          { ad: "Boş", renk: RENK.bos },
        ].map((s) => (
          <span key={s.ad} className="flex items-center gap-2">
            <span className="w-3 h-2.5 rounded-sm" style={{ background: s.renk }} aria-hidden="true" />
            <span className="text-[10px] font-black uppercase tracking-widest text-slate-500">{s.ad}</span>
          </span>
        ))}
        <span className="text-[10px] font-bold text-slate-400">
          Bar uzunluğu konudaki soru sayısını gösterir.
        </span>
      </div>
    </div>
  );
}
