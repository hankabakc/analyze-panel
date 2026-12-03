package com.hankabakc.analyzepanel.analysis.service;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Onaylanacak karnenin denemeleri, öğrencinin onaylı karneleriyle karşılaştırılır.
 * Deneme kimliği ham ad + tarihtir. Çoklu karnenin konu verisi denemelere ayrıştırılamadığı için
 * kısmi örtüşme onaylanamaz; yeni karne eskisini tamamen kapsıyorsa eskisinin yerine geçebilir.
 */
public final class ExamOverlap {

    /** @param covered tamamen kapsanan eski karneler; @param shared kısmi örtüşmede ortak denemeler */
    public record Result(Set<UUID> covered, Set<String> shared) {
        public boolean partial() { return !shared.isEmpty(); }
    }

    private ExamOverlap() {}

    public static Result check(Set<String> newExams, Map<UUID, Set<String>> approved) {
        Set<UUID> covered = new LinkedHashSet<>();
        Set<String> shared = new LinkedHashSet<>();
        approved.forEach((reportId, exams) -> {
            if (exams.isEmpty() || exams.stream().noneMatch(newExams::contains)) return;
            if (newExams.containsAll(exams)) {
                covered.add(reportId);
            } else {
                exams.stream().filter(newExams::contains).forEach(shared::add);
            }
        });
        return new Result(covered, shared);
    }

    public static String key(String rawName, Object date) {
        return rawName + "|" + ExamDate.format(date);
    }

    /**
     * Karnedeki ad, seçilen öğrencinin adıyla uyuşuyor mu. Türkçe harf ve büyük/küçük harf farkı
     * yok sayılır; ikinci ad gibi fazlalık sorun sayılmaz (bir adın kelimeleri diğerinde varsa uyuşur).
     * Okunamayan ad uyuşmazlık sayılmaz; uyarı yanlış alarm vermesin.
     */
    public static boolean sameStudent(String pdfName, String systemName) {
        if (pdfName == null || pdfName.isBlank() || systemName == null || systemName.isBlank()) return true;
        Set<String> a = words(pdfName), b = words(systemName);
        return a.containsAll(b) || b.containsAll(a);
    }

    private static Set<String> words(String name) {
        String s = name.toLowerCase(Locale.forLanguageTag("tr")).replace('ı', 'i');
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return Arrays.stream(s.split("[^a-z]+")).filter(w -> !w.isEmpty()).collect(Collectors.toCollection(HashSet::new));
    }
}
