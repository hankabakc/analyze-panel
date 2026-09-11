package com.hankabakc.analyzepanel.psychtest.dto;

import java.util.UUID;

/**
 * MarkPsychResultsSeenRequest: Psikolojik test sonuçlarını görüldü olarak işaretleme isteği (T-062).
 * 
 * Standartlar:
 * - Immutability: DTO yapısı Java record tipindedir.
 *
 * @param studentId Sonuçları görüldü sayılacak öğrencinin kimliği (öğretmenler için zorunludur; yöneticiler için null geçilirse tüm sonuçlar görüldü sayılır).
 */
public record MarkPsychResultsSeenRequest(
        UUID studentId
) {
}
