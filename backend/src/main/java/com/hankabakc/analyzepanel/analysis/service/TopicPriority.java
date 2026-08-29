package com.hankabakc.analyzepanel.analysis.service;

import com.hankabakc.analyzepanel.analysis.dto.AnalysisResponse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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
     * of: Ders listesinden öncelik sırasına dizilmiş konuları çıkarır.
     *
     * <p>Sıra: önce başarı oranı düşük olan, oranlar eşitse soru sayısı çok olan.
     * Soru sayısı ikinci ölçüt çünkü %50'lik iki konudan 10 soruluk olan,
     * 2 soruluk olandan daha çok net kaybettiriyor.</p>
     *
     * @param lessons Karnenin ders ve konu kırılımı (null olabilir)
     * @return En çok çalışma gerektiren konular, en fazla {@value #MAX_ITEMS} tane
     */
    public static List<AnalysisResponse.PriorityTopicDto> of(List<AnalysisResponse.LessonDto> lessons) {
        if (lessons == null || lessons.isEmpty()) {
            return List.of();
        }

        List<AnalysisResponse.PriorityTopicDto> weak = new ArrayList<>();
        for (AnalysisResponse.LessonDto lesson : lessons) {
            if (lesson.topics() == null) continue;
            for (AnalysisResponse.TopicDto topic : lesson.topics()) {
                int total = nz(topic.totalQuestions());
                int correct = nz(topic.correctCount());
                int wrong = nz(topic.wrongCount());

                if (total < MIN_QUESTIONS || correct >= total) continue;

                int empty = Math.max(0, total - correct - wrong);
                double rate = correct * 100.0 / total;
                weak.add(new AnalysisResponse.PriorityTopicDto(
                        lesson.lessonName(), topic.topicName(), total, correct, wrong, empty, rate));
            }
        }

        weak.sort(Comparator
                .comparingDouble(AnalysisResponse.PriorityTopicDto::successRate)
                .thenComparing(Comparator.comparingInt(AnalysisResponse.PriorityTopicDto::totalQuestions).reversed()));

        return List.copyOf(weak.subList(0, Math.min(MAX_ITEMS, weak.size())));
    }

    /**
     * asText: Aynı listenin düz metin karşılığı. Veritabanında saklanan özet alanı için kullanılır.
     */
    public static String asText(List<AnalysisResponse.PriorityTopicDto> topics) {
        if (topics == null || topics.isEmpty()) {
            return "Bu karnede net bir eksik konu görünmüyor; tüm konularda tam başarı sağlanmış.";
        }
        StringBuilder sb = new StringBuilder("Öncelik verilmesi gereken konular:\n");
        for (AnalysisResponse.PriorityTopicDto t : topics) {
            sb.append(String.format("• %s — %s (%d soruda %d doğru, %%%.0f)%n",
                    t.lessonName(), t.topicName(), t.totalQuestions(), t.correctCount(), t.successRate()));
        }
        return sb.toString().trim();
    }

    private static int nz(Integer value) {
        return value == null ? 0 : value;
    }
}
