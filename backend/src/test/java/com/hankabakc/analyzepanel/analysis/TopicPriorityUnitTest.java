package com.hankabakc.analyzepanel.analysis;

import com.hankabakc.analyzepanel.analysis.dto.AnalysisResponse;
import com.hankabakc.analyzepanel.analysis.service.TopicPriority;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TopicPriorityUnitTest {

    private static final double PUAN_PER_NET = 4.44;

    @Test
    @DisplayName("T-026: Sıralama başarı oranına değil kaçırılan soru/puan sayısına göre yapılır (5'te 3 doğru > 2'de 1 doğru)")
    void testSortingByLostQuestions_PrioritizesHigherLostPointsOverLowerRate() {
        // Konu A: 2 soruda 1 doğru (%50 başarı, 1 kayıp soru = ≈4.4 puan)
        // Konu B: 5 soruda 3 doğru (%60 başarı, 2 kayıp soru = ≈8.9 puan)
        AnalysisResponse.TopicDto topicA = new AnalysisResponse.TopicDto(
                UUID.randomUUID(), "Konu A", "WRONG", null, 2, 1, 1);
        AnalysisResponse.TopicDto topicB = new AnalysisResponse.TopicDto(
                UUID.randomUUID(), "Konu B", "WRONG", null, 5, 3, 2);

        AnalysisResponse.LessonDto lesson = new AnalysisResponse.LessonDto(
                UUID.randomUUID(), "Matematik", 4, 3, 0, BigDecimal.valueOf(57.1), List.of(topicA, topicB));

        List<AnalysisResponse.PriorityTopicDto> result = TopicPriority.of(List.of(lesson), PUAN_PER_NET);

        assertEquals(2, result.size());
        // Konu B (2 kayıp soru, 8.9 puan) Konu A'nın (%50 ama 1 kayıp soru) önüne geçmeli!
        assertEquals("Konu B", result.get(0).topicName(), "Daha fazla puan kazandıracak konu (2 kayıp) ilk sırada olmalıdır.");
        assertEquals(8.9, result.get(0).lostPoints());
        assertEquals(5, result.get(0).totalQuestions());
        assertEquals(3, result.get(0).correctCount());

        assertEquals("Konu A", result.get(1).topicName());
        assertEquals(4.4, result.get(1).lostPoints());
    }

    @Test
    @DisplayName("T-026: Kronik konular kümesindeki konular chronic=true olarak işaretlenir")
    void testChronicMarking() {
        AnalysisResponse.TopicDto topic = new AnalysisResponse.TopicDto(
                UUID.randomUUID(), "Çaprazlamalar", "WRONG", null, 5, 3, 2);
        AnalysisResponse.LessonDto lesson = new AnalysisResponse.LessonDto(
                UUID.randomUUID(), "Fen Bilimleri", 3, 2, 0, BigDecimal.valueOf(60.0), List.of(topic));

        Set<String> chronicTopics = Set.of("Çaprazlamalar");
        List<AnalysisResponse.PriorityTopicDto> result = TopicPriority.of(List.of(lesson), PUAN_PER_NET, chronicTopics);

        assertEquals(1, result.size());
        assertTrue(result.get(0).chronic(), "Kronik konu chronic=true olmalıdır.");
    }

    @Test
    @DisplayName("T-026: Tekil modda veya kronik olmayan konularda chronic=false olur")
    void testNonChronicMarking() {
        AnalysisResponse.TopicDto topic = new AnalysisResponse.TopicDto(
                UUID.randomUUID(), "Basınç", "WRONG", null, 6, 4, 2);
        AnalysisResponse.LessonDto lesson = new AnalysisResponse.LessonDto(
                UUID.randomUUID(), "Fen Bilimleri", 4, 2, 0, BigDecimal.valueOf(66.7), List.of(topic));

        List<AnalysisResponse.PriorityTopicDto> result = TopicPriority.of(List.of(lesson), PUAN_PER_NET);

        assertEquals(1, result.size());
        assertFalse(result.get(0).chronic(), "Tekil veya kronik olmayan konuda chronic=false olmalıdır.");
    }

    @Test
    @DisplayName("T-026: asText çıktısı yaklaşık puanı ve kronik durumunu içerir")
    void testAsTextFormatting() {
        AnalysisResponse.PriorityTopicDto dto = new AnalysisResponse.PriorityTopicDto(
                "Fen Bilimleri", "Çaprazlamalar", 5, 3, 2, 0, 60.0, 8.9, true);

        String text = TopicPriority.asText(List.of(dto));

        assertTrue(text.contains("Çaprazlamalar"));
        assertTrue(text.contains("≈8,9 puan") || text.contains("≈8.9 puan"), "Puan bilgisi metinde yer almalıdır.");
        assertTrue(text.contains("Son 2 denemede de yanlış"), "Kronik bilgisi metinde yer almalıdır.");
    }
}
