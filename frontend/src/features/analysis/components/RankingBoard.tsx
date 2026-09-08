import { useEffect, useState } from "react";
import { analysisApi } from "@/lib/api";
import type { RankingEntry } from "@/lib/types";
import { Card } from "@/components/ui/card";

/**
 * RankingBoard: Denemelere göre sıralama tablosu (T-038 / T-038A).
 *
 * <p>Bu bileşen <b>maskeleme yapmaz.</b> Gösterilecek ad sunucuda kararlaştırılır ve buraya
 * hazır gelir (APP-02 §1): öğrenci yalnızca kendi adını, öğretmen ve yönetici tüm adları görür
 * (T-038A / APP-03 §3 istisnası). İstemcide gizlenen bir liste tutulmaz — ağ yanıtında başka
 * öğrencinin kimliği öğrenci için hiç yoktur.</p>
 *
 * <p>Etiketler sıraya bağlıdır ("3. Öğrenci"); kişiye ait kalıcı bir takma ad değildir.</p>
 */
export function RankingBoard() {
  const [rows, setRows] = useState<RankingEntry[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [hata, setHata] = useState(false);

  useEffect(() => {
    let iptal = false;
    analysisApi
      .getRanking()
      .then((res) => { if (!iptal) setRows(res.data.data); })
      .catch(() => { if (!iptal) setHata(true); })
      .finally(() => { if (!iptal) setIsLoading(false); });
    return () => { iptal = true; };
  }, []);

  if (isLoading) {
    return (
      <Card className="rounded-[2rem] border-0 shadow-lg bg-white p-10 text-center">
        <p className="text-[11px] font-black uppercase tracking-widest text-slate-400">Sıralama yükleniyor…</p>
      </Card>
    );
  }

  if (hata) {
    return (
      <Card className="rounded-[2rem] border-0 shadow-lg bg-white p-10 text-center">
        <p className="text-sm font-black text-slate-700">Sıralama getirilemedi.</p>
      </Card>
    );
  }

  if (rows.length === 0) {
    return (
      <Card className="rounded-[2rem] border-0 shadow-lg bg-white p-10 text-center">
        <p className="text-sm font-black text-slate-700">Henüz sıralama oluşmadı.</p>
        <p className="text-[11px] font-bold text-slate-400 mt-2">
          Sıralama yalnızca onaylanmış denemelerden hesaplanır.
        </p>
      </Card>
    );
  }

  return (
    <div className="space-y-4">
      <div className="flex items-baseline justify-between gap-4">
        <h3 className="text-xl font-black tracking-tight text-slate-900">Deneme Sıralaması</h3>
        <span className="text-[9px] font-black uppercase tracking-widest text-slate-400">
          {rows.length} katılımcı · onaylı denemelerin net ortalaması
        </span>
      </div>

      <Card className="rounded-[2rem] border-0 shadow-lg bg-white overflow-hidden">
        <ol className="divide-y divide-slate-50">
          {rows.map((r) => (
            <li
              key={r.rank}
              className={`flex items-center justify-between gap-4 px-8 py-4 ${
                r.isSelf ? "bg-cyan-50" : ""
              }`}
            >
              <div className="flex items-center gap-4 min-w-0">
                <span
                  className={`w-9 h-9 shrink-0 rounded-xl flex items-center justify-center text-xs font-black ${
                    r.isSelf ? "bg-cyan-500 text-white" : "bg-slate-100 text-slate-500"
                  }`}
                >
                  {r.rank}
                </span>
                <span className={`text-sm truncate ${r.isSelf ? "font-black text-cyan-900" : "font-bold text-slate-700"}`}>
                  {r.displayName}
                  {r.isSelf && (
                    <span className="ml-2 text-[9px] font-black uppercase tracking-widest text-cyan-600">Sen</span>
                  )}
                </span>
              </div>
              <div className="shrink-0 text-right">
                <span className="block text-sm font-black tabular-nums text-slate-900">
                  {r.averageNet.toFixed(2)} net
                </span>
                <span className="block text-[10px] font-bold text-slate-400">{r.examCount} deneme</span>
              </div>
            </li>
          ))}
        </ol>
      </Card>

      <p className="text-[10px] font-bold text-slate-400 leading-relaxed">
        Diğer öğrenciler sıra numarasıyla gösterilir. Etiket kişiye değil sıraya aittir; aynı etiket
        farklı zamanlarda farklı kişiye denk gelebilir.
      </p>
    </div>
  );
}
