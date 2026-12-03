package com.hankabakc.analyzepanel.analysis.service;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Yayınevinin ham deneme adından ekranda gösterilecek kısa adı üretir.
 * Ham ad kimlik olarak saklanır; kısa ad her okumada yeniden üretilir, ayrıca tutulmaz.
 */
public final class ExamName {

    private static final Locale TR = Locale.forLanguageTag("tr");
    /** "( 2025-2026 )" eğitim yılı ve "(13022008)" sınav kodu */
    private static final Pattern YEAR_OR_CODE = Pattern.compile("\\(\\s*(\\d{4}\\s*-\\s*\\d{4}|\\d{5,})\\s*\\)");

    private ExamName() {}

    public static String shortName(String raw) {
        if (raw == null || raw.isBlank()) return raw;
        String s = YEAR_OR_CODE.matcher(raw).replaceAll(" ").replaceAll("\\s+", " ").trim();
        s = dropSeriesPrefix(s);
        return s.equals(s.toUpperCase(TR)) ? titleCase(s) : s;
    }

    /**
     * Sinavza adları "SERİ-SINAV ADI" biçiminde; ikinci yarı aynı kelimeyle başlıyorsa seri adı tekrardır
     * ("PRUVA ... LGS-3-PRUVA ... LGS-3", "HİPER ZEKA LGS 2-HİPER ZEKA TG LGS-2"). "LGS-3" gibi tirelere dokunulmaz.
     */
    private static String dropSeriesPrefix(String s) {
        String first = s.split(" ")[0];
        for (int i = s.indexOf('-'); i > 0; i = s.indexOf('-', i + 1)) {
            String right = s.substring(i + 1).trim();
            if (right.startsWith(first + " ") || right.equals(first)) return right;
        }
        return s;
    }

    /** Ünlüsüz kısaltmalar (LGS, TG, KTT) ve rakamlı kelimeler (LGS-3) büyük harf kalır. */
    private static String titleCase(String s) {
        StringBuilder out = new StringBuilder();
        for (String w : s.split(" ")) {
            if (!out.isEmpty()) out.append(' ');
            if (w.matches(".*\\d.*") || !w.matches(".*[AEIİOÖUÜ].*")) {
                out.append(w);
            } else {
                String lower = w.toLowerCase(TR);
                out.append(lower.substring(0, 1).toUpperCase(TR)).append(lower.substring(1));
            }
        }
        return out.toString();
    }
}
