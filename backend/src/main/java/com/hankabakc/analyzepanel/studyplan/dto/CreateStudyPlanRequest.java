package com.hankabakc.analyzepanel.studyplan.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * CreateStudyPlanRequest: Öğretmenin öğrenciye çalışma planı atama isteğidir.
 */
public record CreateStudyPlanRequest(
    @NotNull(message = "Öğrenci ID boş bırakılamaz.")
    UUID studentId,

    /** Boşsa ödev hemen başlar. */
    Instant startsAt,
    @NotNull(message = "Bitiş zamanı boş bırakılamaz.")
    Instant endsAt,

    @NotEmpty(message = "En az bir çalışma planı kalemi eklenmelidir.")
    @Valid
    List<CreateStudyPlanItemRequest> items
) {}
