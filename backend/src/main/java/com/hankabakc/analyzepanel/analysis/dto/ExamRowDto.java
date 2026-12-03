package com.hankabakc.analyzepanel.analysis.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Öğrencinin "Denemeler" tablosundaki bir satır. change: bir önceki denemeye göre net farkı. */
public record ExamRowDto(UUID reportId, String name, String rawName, String date, BigDecimal score, BigDecimal change) {}
