import { useState, useEffect } from "react";
import { useNavigate } from "react-router-dom";
import { useUrlParam } from "@/lib/useUrlParam";
import { useAuth } from "@/lib/auth-context";
import { analysisApi, membershipApi } from "@/lib/api";
import type { User, AnalysisData } from "@/lib/types";
import { Card, CardContent } from "@/components/ui/card";
import { FileBarChart2, ChevronRight, Users, Info } from "@/components/icons";
import AnalysisDetail from "@/pages/AnalysisDetail";

/**
 * ReportsPage: Kullanıcı rolüne göre analiz raporlarını listeleyen merkezi sayfa (T-047).
 *
 * <p>Erişim Prensipleri:
 * - Öğrenci: Yalnızca kendi raporlarını görür.
 * - Öğretmen: Yalnızca eşleştiği öğrencileri ve onların raporlarını görür.
 * - Yönetici: Tüm öğrencileri ve raporlarını görür.
 * Karneler tek havuzdur: sayfa doğrudan seçili öğrencinin gelişim dosyasını gösterir.
 * Onaylanmamış karneler üstte listelenir ve kontrol ekranına gider.</p>
 */
export default function ReportsPage() {
  const { user } = useAuth();
  const navigate = useNavigate();

  // Öğretmen / Yönetici için öğrenci listesi ve seçili öğrenci
  const [students, setStudents] = useState<User[]>([]);
  const [selectedStudentId, setSelectedStudentId] = useUrlParam("ogrenci");

  // Rapor listesi ve yüklenme durumu
  const [reports, setReports] = useState<AnalysisData[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isReportsLoading, setIsReportsLoading] = useState(false);

  useEffect(() => {
    if (!user) return;

    if (user.role === "STUDENT") {
      // Öğrenci doğrudan kendi raporlarını çeker
      analysisApi
        .getStudentReports(user.id)
        .then((res) => {
          setReports((res.data.data as unknown as AnalysisData[]) || []);
        })
        .catch(() => setReports([]))
        .finally(() => setIsLoading(false));
    } else {
      // Öğretmen veya Yönetici öğrenci listesini çeker
      const fetchStudents = user.role === "TEACHER"
        ? membershipApi.getMyStudents()
        : membershipApi.getStudents();

      fetchStudents
        .then((res) => {
          const list = res.data.data || [];
          setStudents(list);
          // Adresteki seçim (karneden geri dönüş) korunur; yoksa ilk öğrenci
          if (list.length > 0 && !list.some(st => st.id === new URLSearchParams(window.location.search).get("ogrenci"))) {
            setSelectedStudentId(list[0].id);
          }
        })
        .catch(() => setStudents([]))
        .finally(() => setIsLoading(false));
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps -- setter adres değişince yenilenir; liste yalnızca kullanıcı değişince çekilir
  }, [user]);

  // Öğrenci seçimi değiştiğinde raporları getir (Öğretmen / Yönetici)
  useEffect(() => {
    if (!selectedStudentId || user?.role === "STUDENT") return;

    setIsReportsLoading(true);
    analysisApi
      .getStudentReports(selectedStudentId)
      .then((res) => {
        setReports((res.data.data as unknown as AnalysisData[]) || []);
      })
      .catch(() => setReports([]))
      .finally(() => setIsReportsLoading(false));
  }, [selectedStudentId, user?.role]);

  if (isLoading) {
    return (
      <div className="w-full flex flex-col items-center justify-center gap-6 py-32">
        <div className="w-10 h-10 border-[5px] border-cyan-500 border-t-transparent rounded-full animate-spin"></div>
        <p className="text-sm text-slate-500">Raporlar Yükleniyor</p>
      </div>
    );
  }

  // ÖĞRENCİ GÖRÜNÜMÜ: karneler tek havuzda, doğrudan gelişim dosyası
  if (user?.role === "STUDENT") {
    return reports.length === 0 ? (
      <Card className="rounded-xl border-2 border-dashed border-slate-200 bg-slate-50/50 p-12 sm:p-24 text-center">
        <Info className="h-10 w-10 text-slate-300 mx-auto mb-4" />
        <p className="text-slate-400 font-semibold text-xs tracking-normal">Henüz onaylanmış bir karnen bulunmuyor.</p>
      </Card>
    ) : (
      <AnalysisDetail embeddedStudentId={user.id} />
    );
  }

  // ÖĞRETMEN VE YÖNETİCİ GÖRÜNÜMÜ
  const selectedStudent = students.find((s) => s.id === selectedStudentId);
  const pending = reports.filter((r) => r.status !== "APPROVED" && r.status !== "REJECTED");

  return (
    <div className="w-full space-y-8 animate-in fade-in duration-500 pb-20">
      <div className="flex flex-col gap-2">
        <h2 className="text-2xl sm:text-3xl font-semibold text-slate-900 tracking-tight flex items-center gap-3">
          <FileBarChart2 className="h-7 w-7 sm:h-8 sm:w-8 text-blue-500" />
          Analiz Raporları
        </h2>
        <p className="text-sm text-slate-500">
          Öğrenci Bazlı Karne ve Gelişim Raporları
        </p>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-8">
        {/* SOL: Öğrenci Seçim Listesi */}
        <div className="lg:col-span-1 space-y-4">
          <h3 className="text-lg font-semibold text-slate-900 tracking-tight flex items-center gap-2">
            <Users className="h-5 w-5 text-blue-500" />
            {user?.role === "TEACHER" ? "Öğrencilerim" : "Tüm Öğrenciler"}
          </h3>

          {students.length === 0 ? (
            <Card className="rounded-xl border-2 border-dashed border-slate-200 bg-slate-50/50 p-12 text-center">
              <p className="text-slate-400 font-semibold text-xs tracking-normal">
                Henüz kayıtlı öğrenci bulunmuyor.
              </p>
            </Card>
          ) : (
            <div className="space-y-3 max-h-[600px] overflow-y-auto pr-2">
              {students.map((student) => (
                <div
                  key={student.id}
                  onClick={() => setSelectedStudentId(student.id)}
                  className={`p-5 rounded-xl border-2 cursor-pointer transition-all tap-44 flex items-center justify-between ${
                    selectedStudentId === student.id
                      ? "border-blue-500 bg-blue-50/40 shadow-md scale-[1.02]"
                      : "border-slate-100 bg-white hover:border-slate-200"
                  }`}
                >
                  <div className="min-w-0">
                    <h5 className="font-semibold text-sm text-slate-900 tracking-tight truncate">{student.fullName}</h5>
                    <p className="text-xs font-medium text-slate-400 tracking-wide mt-0.5 truncate">
                      {student.email}
                    </p>
                  </div>
                  {selectedStudentId === student.id && (
                    <div className="w-2 h-2 rounded-full bg-blue-500 shrink-0 ml-2"></div>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>

        {/* SAĞ: Seçilen Öğrencinin Raporları */}
        <div className="lg:col-span-2 space-y-6">
          {!selectedStudentId ? (
            <Card className="rounded-xl border-2 border-dashed border-slate-200 bg-slate-50/50 p-12 sm:p-24 text-center">
              <Info className="h-10 w-10 text-slate-300 mx-auto mb-4" />
              <p className="text-slate-400 font-semibold text-xs tracking-normal">
                Soldan bir öğrenci seçerek analiz raporlarını görüntüleyin.
              </p>
            </Card>
          ) : (
            <div className="space-y-6">
              <h4 className="text-lg font-semibold text-slate-900 tracking-tight">{selectedStudent?.fullName}</h4>

              {isReportsLoading ? (
                <div className="py-20 flex flex-col items-center justify-center gap-4">
                  <div className="w-8 h-8 border-4 border-blue-500 border-t-transparent rounded-full animate-spin"></div>
                  <p className="text-sm text-slate-500">Yükleniyor…</p>
                </div>
              ) : (
                <>
                  {/* Onaylanmamış karneler havuza girmez; kontrol ekranına buradan gidilir */}
                  {pending.length > 0 && (
                    <div className="space-y-3">
                      <h5 className="text-sm font-medium text-slate-700">Onay bekleyen karneler</h5>
                      {pending.map((report) => (
                        <Card
                          key={report.id}
                          onClick={() => navigate(`/analysis/${report.id}`)}
                          className={`rounded-xl border border-amber-200 shadow-none bg-white group cursor-pointer ${report.status === "PROCESSING" ? "opacity-60 pointer-events-none" : ""}`}
                        >
                          <CardContent className="p-4 flex items-center justify-between gap-4">
                            <div className="min-w-0">
                              <p className="text-sm font-medium text-slate-900 truncate">{report.examTitle}</p>
                              <p className="text-xs text-slate-500 mt-0.5">
                                {report.status === "PROCESSING" ? "Hazırlanıyor" : report.status === "FAILED" ? "Okunamadı" : "Onay bekliyor"} · Yüklendi {new Date(report.processedAt).toLocaleDateString("tr-TR")}
                              </p>
                            </div>
                            <ChevronRight className="h-5 w-5 text-slate-300 group-hover:text-blue-500 shrink-0" />
                          </CardContent>
                        </Card>
                      ))}
                    </div>
                  )}

                  {reports.some((r) => r.status === "APPROVED") ? (
                    <AnalysisDetail key={selectedStudentId} embeddedStudentId={selectedStudentId} />
                  ) : (
                    <Card className="rounded-xl border-2 border-dashed border-slate-200 bg-slate-50/50 p-12 sm:p-20 text-center">
                      <Info className="h-8 w-8 text-slate-300 mx-auto mb-3" />
                      <p className="text-slate-400 font-semibold text-xs tracking-normal">Bu öğrencinin onaylanmış karnesi yok; gelişim dosyası ilk onaydan sonra oluşur.</p>
                    </Card>
                  )}
                </>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
