package com.hankabakc.analyzepanel.analysis.service;

import com.hankabakc.analyzepanel.analysis.dto.AnalysisResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * LgsScoreCalculator: Netten yaklaşık LGS puanı ve hedef okul karşılaştırması yapar (T-028).
 *
 * <p>LGS'de Türkçe, Matematik ve Fen netleri 4, İnkılap, Din ve İngilizce netleri 1 katsayıyla
 * sayılır; en yüksek katsayılı net 4×60 + 1×30 = 270'tir ve 100–500 aralığına yayılır
 * (1 katsayılı net ≈ 400 / 270 ≈ 1,48 puan). Ülke ortalamasıyla standartlaştırma yapılamadığı
 * için sonuç tahmindir; ekranda "≈" ile gösterilir.</p>
 *
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>İş kuralları ve ölçek dönüşümleri sunucuda yapılır; istemci aritmetik hesaplamaz.</li>
 *   <li>DRY: Taban puan ve 1 net puan katsayısı tek bir merkezde yönetilir.</li>
 *   <li>Doğru ve dürüst bilgi sunulur; net ile LGS puanı doğrudan karşılaştırılamaz.</li>
 *   <li>Ayarlanabilir katsayılar koda gömülmez, yapılandırmadan okunur.</li>
 * </ul>
 */
@Component
public class LgsScoreCalculator {

    private final double puanPerNet;
    private final double tabanPuan;

    public LgsScoreCalculator(
            @Value("${analysis.lgs.puan-per-agirlikli-net:1.4815}") double puanPerNet,
            @Value("${analysis.lgs.taban-puan:100.0}") double tabanPuan) {
        // T-028B: netGap hesabı puanPerNet'e böler. Sıfır veya negatif katsayı yapılandırma
        // hatasıdır; sessizce Infinity üretip istemciye geçersiz JSON göndermek yerine
        // uygulama açılışta durur.
        if (puanPerNet <= 0) {
            throw new IllegalArgumentException(
                    "analysis.lgs.puan-per-agirlikli-net sıfırdan büyük olmalıdır, verilen: " + puanPerNet);
        }
        this.puanPerNet = puanPerNet;
        this.tabanPuan = tabanPuan;
    }

    public double getPuanPerNet() {
        return puanPerNet;
    }

    public double getTabanPuan() {
        return tabanPuan;
    }

    /** LGS ders katsayısı: Türkçe, Matematik, Fen 4; diğerleri 1. */
    public static int weight(String lessonName) {
        String n = lessonName == null ? "" : lessonName.toLowerCase(java.util.Locale.forLanguageTag("tr"));
        return n.contains("türkçe") || n.contains("matematik") || n.startsWith("fen") ? 4 : 1;
    }

    /** Deneme başına ortalama katsayılı net: Σ katsayı × (D − Y/3) / deneme sayısı. */
    public static double weightedNet(java.util.List<AnalysisResponse.LessonDto> lessons, int examCount) {
        if (lessons == null || examCount <= 0) return 0;
        double sum = 0;
        for (var l : lessons) {
            sum += weight(l.lessonName()) * (nz(l.correct()) - nz(l.wrong()) / 3.0);
        }
        return sum / examCount;
    }

    private static int nz(Integer v) { return v == null ? 0 : v; }

    /**
     * calculatePredictedScore: Katsayılı neti yaklaşık LGS puanına çevirir: 100 + katsayılı net × puan.
     *
     * @return 1 ondalık basamağa yuvarlanmış tahmini LGS puanı
     */
    public double calculatePredictedScore(double weightedNet) {
        double raw = tabanPuan + (weightedNet * puanPerNet);
        return Math.round(raw * 10.0) / 10.0;
    }

    /**
     * compareWithTarget: Hedeflenen okul ile öğrencinin performansını karşılaştırır (T-028).
     *
     * @param schoolName Hedef okulun adı
     * @param targetScore Hedef okulun taban puanı
     * @param averageNet Öğrencinin ortalama neti (ekranda olduğu gibi gösterilir)
     * @param weightedNet Deneme başına ortalama katsayılı net (puan bundan tahmin edilir)
     * @return Hedef okul karşılaştırma detay DTO'su (hedef okul yoksa null)
     */
    public AnalysisResponse.TargetComparisonDto compareWithTarget(
            String schoolName, BigDecimal targetScore, double averageNet, double weightedNet) {
        if (schoolName == null || targetScore == null || targetScore.doubleValue() <= 0) {
            return null;
        }

        double target = targetScore.doubleValue();
        double predicted = calculatePredictedScore(weightedNet);
        int compatibility = (int) Math.min(100, Math.max(0, Math.round((predicted / target) * 100.0)));
        double scoreGap = Math.round((target - predicted) * 10.0) / 10.0;
        // Kalan puan Türkçe, Matematik veya Fen neti (katsayı 4) cinsinden
        double netGap = Math.round((scoreGap / (4 * puanPerNet)) * 10.0) / 10.0;

        return new AnalysisResponse.TargetComparisonDto(
                schoolName,
                targetScore,
                Math.round(averageNet * 100.0) / 100.0,
                predicted,
                compatibility,
                scoreGap,
                netGap
        );
    }
}
