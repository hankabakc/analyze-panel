package com.hankabakc.analyzepanel.analysis;

import com.hankabakc.analyzepanel.analysis.dto.AnalysisResponse;
import com.hankabakc.analyzepanel.analysis.service.LgsScoreCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LgsScoreCalculatorUnitTest {

    private final LgsScoreCalculator calculator = new LgsScoreCalculator(1.4815, 100.0);

    @Test
    @DisplayName("Katsayılı net puana çevrilir: tam katsayılı net (270) 500, sıfır net 100 puan")
    void testCalculatePredictedScore() {
        assertEquals(500.0, calculator.calculatePredictedScore(270));
        assertEquals(100.0, calculator.calculatePredictedScore(0));
        assertEquals(248.2, calculator.calculatePredictedScore(100));
    }

    @Test
    @DisplayName("Ders katsayısı: Türkçe, Matematik, Fen 4; İnkılap, Din, İngilizce 1")
    void testWeight() {
        assertEquals(4, LgsScoreCalculator.weight("Türkçe"));
        assertEquals(4, LgsScoreCalculator.weight("Matematik"));
        assertEquals(4, LgsScoreCalculator.weight("Fen Bilimleri"));
        assertEquals(1, LgsScoreCalculator.weight("İnkılap Tarihi"));
        assertEquals(1, LgsScoreCalculator.weight("Din Kültürü"));
        assertEquals(1, LgsScoreCalculator.weight("İngilizce"));
    }

    @Test
    @DisplayName("Katsayılı net: Σ katsayı × (D − Y/3) / deneme sayısı")
    void testWeightedNet() {
        var lessons = List.of(
                new AnalysisResponse.LessonDto(UUID.randomUUID(), "Matematik", 30, 6, 4, BigDecimal.ZERO, List.of()),
                new AnalysisResponse.LessonDto(UUID.randomUUID(), "Din Kültürü", 18, 0, 2, BigDecimal.ZERO, List.of()));
        // 2 deneme: (4 × (30 − 2) + 1 × 18) / 2 = 65
        assertEquals(65.0, LgsScoreCalculator.weightedNet(lessons, 2), 1e-9);
        assertEquals(0.0, LgsScoreCalculator.weightedNet(lessons, 0));
    }

    @Test
    @DisplayName("Hedef karşılaştırması: puan katsayılı netten, kalan net Türkçe/Matematik/Fen neti cinsinden")
    void testCompareWithTarget_UnderTarget() {
        AnalysisResponse.TargetComparisonDto result = calculator.compareWithTarget(
                "Kabataş Erkek Lisesi", BigDecimal.valueOf(500.0), 80.40, 200);

        assertNotNull(result);
        assertEquals("Kabataş Erkek Lisesi", result.schoolName());
        assertEquals(80.40, result.averageNet(), "Ekrandaki net ortalaması olduğu gibi kalır.");
        assertEquals(396.3, result.predictedLgsScore());
        assertEquals(79, result.compatibilityPercent());
        assertEquals(103.7, result.scoreGap());
        assertEquals(17.5, result.netGap());
    }

    @Test
    @DisplayName("Hedefin üzerindeyse uyum %100 tavanında, mesafe negatif")
    void testCompareWithTarget_AboveTarget() {
        AnalysisResponse.TargetComparisonDto result = calculator.compareWithTarget(
                "Anadolu Lisesi", BigDecimal.valueOf(300.0), 80.40, 200);

        assertNotNull(result);
        assertEquals(396.3, result.predictedLgsScore());
        assertEquals(100, result.compatibilityPercent());
        assertEquals(-96.3, result.scoreGap());
        assertEquals(-16.3, result.netGap());
    }

    @Test
    @DisplayName("Sıfır veya negatif puan katsayısı açılışta reddedilir")
    void testConstructor_RejectsNonPositivePuanPerNet() {
        IllegalArgumentException sifir = assertThrows(IllegalArgumentException.class,
                () -> new LgsScoreCalculator(0.0, 100.0));
        assertTrue(sifir.getMessage().contains("puan-per-agirlikli-net"), "Hata mesajı hangi ayarın hatalı olduğunu söylemelidir.");
        assertThrows(IllegalArgumentException.class, () -> new LgsScoreCalculator(-1.0, 100.0));
    }

    @Test
    @DisplayName("Hedef okul seçili değilse karşılaştırma null döner")
    void testCompareWithTarget_NullTarget() {
        assertNull(calculator.compareWithTarget(null, BigDecimal.valueOf(500.0), 80.40, 200));
        assertNull(calculator.compareWithTarget("Okul", null, 80.40, 200));
        assertNull(calculator.compareWithTarget("Okul", BigDecimal.ZERO, 80.40, 200));
    }
}
