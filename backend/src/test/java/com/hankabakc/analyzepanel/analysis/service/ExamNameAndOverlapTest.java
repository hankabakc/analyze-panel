package com.hankabakc.analyzepanel.analysis.service;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ExamNameAndOverlapTest {

    @Test
    void kisaAdYilKodVeTekrarAtilir() {
        assertEquals("Pruva Süreç Değerlendirme LGS-3",
                ExamName.shortName("PRUVA SÜREÇ DEĞERLENDİRME LGS-3 ( 2025-2026 )-PRUVA SÜREÇ DEĞERLENDİRME LGS-3"));
        assertEquals("Hiper Zeka TG LGS-2", ExamName.shortName("HİPER ZEKA LGS 2-HİPER ZEKA TG LGS-2"));
        assertEquals("Okyanus Master KTT-2",
                ExamName.shortName("OKYANUS MASTER KTT-2 (13022008) ( 2025-2026 )-OKYANUS MASTER KTT-2 (13022008)"));
        assertEquals("Pisagor Sınıf İçi Prova LGS-3", ExamName.shortName("PİSAGOR SINIF İÇİ PROVA LGS-3"));
        assertEquals("Üçdörtbeş TG LGS Şubat 2026", ExamName.shortName("ÜÇDÖRTBEŞ LGS-ÜÇDÖRTBEŞ TG LGS ŞUBAT 2026"));
        assertEquals("Genel Deneme 5 (Demo Yayınları)", ExamName.shortName("Genel Deneme 5 (Demo Yayınları)"));
    }

    @Test
    void karnedekiAdlaOgrenciEslesir() {
        UUID zeynep = UUID.randomUUID(), ali = UUID.randomUUID(), ali2 = UUID.randomUUID();
        var students = Map.of(zeynep, "Zeynep Arslan", ali, "Ali Kaya", ali2, "Ali Veli Kaya");
        assertEquals(zeynep, ExamOverlap.matchStudent("ZEYNEP ARSLAN", students));
        assertEquals(ali, ExamOverlap.matchStudent("ALİ KAYA", students)); // birebir aynı ad, fazlalıklı addan önce gelir
        org.junit.jupiter.api.Assertions.assertNull(ExamOverlap.matchStudent("Kaya", students)); // iki öğrenciye uyuyor
        org.junit.jupiter.api.Assertions.assertNull(ExamOverlap.matchStudent("Mehmet Can", students));
        org.junit.jupiter.api.Assertions.assertNull(ExamOverlap.matchStudent(null, students));
    }

    @Test
    void ortusme() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        var r = ExamOverlap.check(Set.of("x", "y", "z"),
                Map.of(a, Set.of("x", "y"), b, Set.of("q"), c, Set.of()));
        assertEquals(Set.of(a), r.covered());
        assertFalse(r.partial());

        r = ExamOverlap.check(Set.of("x", "y"), Map.of(a, Set.of("y", "w")));
        assertTrue(r.covered().isEmpty());
        assertEquals(Set.of("y"), r.shared());
    }

    @Test
    void isimKarsilastirma() {
        assertTrue(ExamOverlap.sameStudent("GÖKALP YILMAZ", "Gökalp Yılmaz"));
        assertTrue(ExamOverlap.sameStudent("ALİ KEMAL ŞAHİN", "Ali Şahin"));
        assertTrue(ExamOverlap.sameStudent(null, "Ali Şahin"));
        assertFalse(ExamOverlap.sameStudent("YUSUF ERDEM", "Ali Şahin"));
    }
}
