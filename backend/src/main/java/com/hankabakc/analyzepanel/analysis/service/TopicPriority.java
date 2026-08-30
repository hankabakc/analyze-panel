package com.hankabakc.analyzepanel.analysis.service;

import com.hankabakc.analyzepanel.analysis.dto.AnalysisResponse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * TopicPriority: Öğrencinin hangi konuya önce çalışması gerektiğini karne verisinden türetir.
 *
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>APP-01 §2.1: Sıralama bir iş kuralıdır ve yalnızca burada yaşar. İstemci sıralamayı
 *       yeniden hesaplamaz; sunucunun verdiği listeyi gösterir.</li>
 *   <li>APP-01 §2.7: Kural tabanlı, ücretsiz ve deterministik. Aynı karne her zaman aynı
 *       sırayı üretir; dış bir servise çağrı yapılmaz.</li>
 *   <li>ENG-01 §1.2 (DRY): Hem yapısal liste hem de metin özeti bu tek kaynaktan üretilir.
 *       Kural iki yerde yaşasaydı ikisi zamanla ayrışırdı.</li>
 *   <li>UYGULAMA_OZELLIKLERI.md §5: Ayarlanabilir parametreler (1 net puan katsayısı) koda
 *       gömülmez, dışarıdan parametre olarak alınır.</li>
 * </ul>
 */
public final class TopicPriority {

    /** Tek soruluk konular gürültü yapar; anlamlı bir eğilim için en az bu kadar soru aranır. */
    private static final int MIN_QUESTIONS = 2;

    /** Öğretmene tek ekranda gösterilebilecek makul üst sınır. */
    private static final int MAX_ITEMS = 5;

    private TopicPriority() {
    }

    /**
     * of: Ders listesinden öncelik sırasına dizilmiş konuları çıkarır (T-026 / S-014).
     *
     * <p>Sıra (T-026):
     * 1. Kaçırılan soru sayısı (lostQuestions = total - correct) / puan kaybı (azalan sırada).
     * 2. Eşitlikte toplam soru sayısı çok olan (azalan sırada).
     * 3. Yine eşitse başarı oranı düşük olan (artan sırada).</p>
     *
     * @param lessons Karnenin ders ve konu kırılımı (null olabilir)
     * @param puanPerNet 1 netin yaklaşık LGS puan karşılığı (örn: 4.44)
     * @param chronicTopics Son 2 denemede de WRONG olan kronik konu adları kümesi (kümülatif mod için)
     * @return En çok çalışma gerektiren konular, en fazla {@value #MAX_ITEMS} tane
     */
    public static List<AnalysisResponse.PriorityTopicDto> of(
            List<AnalysisResponse.LessonDto> lessons,
            double puanPerNet,
            Set<String> chronicTopics) {
        if (lessons == null || lessons.isEmpty()) {
            return List.of();
        }

        Set<String> chronicSet = chronicTopics != null ? chronicTopics : Set.of();
        List<AnalysisResponse.PriorityTopicDto> weak = new ArrayList<>();

        for (AnalysisResponse.LessonDto lesson : lessons) {
            if (lesson.topics() == null) continue;
            for (AnalysisResponse.TopicDto topic : lesson.topics()) {
                int total = nz(topic.totalQuestions());
                int correct = nz(topic.correctCount());
                int wrong = nz(topic.wrongCount());

                if (total < MIN_QUESTIONS || correct >= total) continue;

                int empty = Math.max(0, total - correct - wrong);
                int lostQuestions = total - correct; // Kaçırılan soru sayısı (wrong + empty)
                double rate = correct * 100.0 / total;
                double lostPointsRaw = lostQuestions * puanPerNet;
                double lostPoints = Math.round(lostPointsRaw * 10.0) / 10.0;
                boolean isChronic = chronicSet.contains(topic.topicName());

                weak.add(new AnalysisResponse.PriorityTopicDto(
                        lesson.lessonName(),
                        topic.topicName(),
                        total,
                        correct,
                        wrong,
                        empty,
                        rate,
                        lostPoints,
                        isChronic
                ));
            }
        }

        // T-026: Sıralama puana / kaçırılan soru sayısına göre azalan
        weak.sort(Comparator
                .comparingInt((AnalysisResponse.PriorityTopicDto t) -> (t.totalQuestions() - t.correctCount())).reversed()
                .thenComparing(Comparator.comparingInt(AnalysisResponse.PriorityTopicDto::totalQuestions).reversed())
                .thenComparingDouble(AnalysisResponse.PriorityTopicDto::successRate));

        // T-029: Sunucu tüm aday havuzunu döndürür (APP-01 §2.1). İstemci sıralama tercihine göre ilk 5'i filtreler.
        return List.copyOf(weak);
    }

    /**
     * of: Tekil karne modu için (kronik geçmişi olmadan) öncelik listesi üretir.
     */
    public static List<AnalysisResponse.PriorityTopicDto> of(
            List<AnalysisResponse.LessonDto> lessons,
            double puanPerNet) {
        return of(lessons, puanPerNet, Set.of());
    }

    /**
     * asText: Aynı listenin düz metin karşılığı. Veritabanında saklanan özet alanı için kullanılır.
     *
     * <p>T-029: Metin özeti tek bir sıralamaya bağlanır; en çok puan/net kazandıracak varsayılan
     * sıralamadaki ilk {@value #MAX_ITEMS} konuyu özetler.</p>
     */
    public static String asText(List<AnalysisResponse.PriorityTopicDto> topics) {
        if (topics == null || topics.isEmpty()) {
            return "Bu karnede net bir eksik konu görünmüyor; tüm konularda tam başarı sağlanmış.";
        }
        StringBuilder sb = new StringBuilder("Öncelik verilmesi gereken konular:\n");
        int count = 0;
        for (AnalysisResponse.PriorityTopicDto t : topics) {
            if (count++ >= MAX_ITEMS) break;
            String chronicText = t.chronic() ? " [Son 2 denemede de yanlış]" : "";
            sb.append(String.format("• %s — %s (%d soruda %d doğru, %%%.0f, ≈%.1f puan)%s%n",
                    t.lessonName(), t.topicName(), t.totalQuestions(), t.correctCount(), t.successRate(), t.lostPoints(), chronicText));
        }
        return sb.toString().trim();
    }

    private static int nz(Integer value) {
        return value == null ? 0 : value;
    }
}
