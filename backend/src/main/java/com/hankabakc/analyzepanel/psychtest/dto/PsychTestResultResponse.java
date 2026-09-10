package com.hankabakc.analyzepanel.psychtest.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * PsychTestResultResponse: Yönetici ve yetkili öğretmenin öğrenci test sonuçlarını ve puanlarını gördüğü DTO.
 * APP-03 §4: Yalnızca yöneticiye ve eşleştiği öğretmene açıktır; öğrenciye dönülmez.
 */
public record PsychTestResultResponse(
        UUID id,
        UUID studentId,
        String studentName,
        String testCode,
        String status,
        Instant assignedAt,
        Instant completedAt,
        Integer stateScore,
        Integer traitScore
) {
}
