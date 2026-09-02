package com.hankabakc.analyzepanel.analysis.service;

import com.hankabakc.analyzepanel.analysis.dto.RankingEntryDto;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.core.security.SecurityUtils;
import com.hankabakc.analyzepanel.membership.service.MembershipService;
import jakarta.persistence.EntityManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * RankingService: Denemelere göre anonim sıralama üretir (T-038 / S-003).
 *
 * <p><b>Maskeleme sunucuda yapılır.</b> İstemciye ham liste hiç gönderilmez: yanıtta başka
 * öğrencinin `id`'si, adı, telefonu, e-postası veya okulu yer almaz (APP-02 §1, APP-01 §2.2).
 * Ağ sekmesini açan öğrenci de yalnızca maskelenmiş hâli görür.</p>
 *
 * <p><b>Etiketler sıraya bağlıdır</b> ("1. Öğrenci", "2. Öğrenci"): etiket kişiye değil sıradaki
 * yere aittir, aynı etiket farklı hafta farklı kişiye denk gelebilir. Bu, kalıcı takma ad
 * yasağıyla uyumludur (APP-02 §1) — kimse haftalar boyunca aynı kişiyi izleyip kimliğini çıkaramaz.</p>
 *
 * <p><b>Küçük grup sınırı yoktur</b> (S-003 → Karar 1, kullanıcı kararı): sıralama katılımcı
 * sayısına bakılmaksızın gösterilir. Bu, APP-02 §1'in "çok küçük listede sıralama gösterilmez"
 * maddesinin bilinçli olarak delinmesidir; gerekçesi ve kabul edilen risk SORULAR.md → S-003'te yazılıdır.</p>
 *
 * <p><b>Kim gerçek adı görür:</b></p>
 * <ul>
 *   <li><b>Öğrenci</b> — yalnızca kendi adını; diğer herkes maskeli.</li>
 *   <li><b>Öğretmen</b> — yalnızca <b>kendisiyle eşleşmiş</b> öğrencilerin adını; eşleşmediklerini
 *       göremez. Bu, APP-03 §3'ün "öğretmen eşleşmediği öğrencinin verisini göremez" KESİN
 *       KURAL'ının gereğidir. Kullanıcı "öğretmenler kimin kim olduğunu görsün" derken bu sınır
 *       korunmuştur; genişletilmesi ayrı bir karar konusudur.</li>
 *   <li><b>Yönetici</b> — tüm adları görür.</li>
 * </ul>
 */
@Service
public class RankingService {

    private final EntityManager entityManager;
    private final SecurityUtils securityUtils;
    private final MembershipService membershipService;

    public RankingService(EntityManager entityManager, SecurityUtils securityUtils,
                          MembershipService membershipService) {
        this.entityManager = entityManager;
        this.securityUtils = securityUtils;
        this.membershipService = membershipService;
    }

    /**
     * getRanking: Onaylı denemelerin net ortalamasına göre sıralanmış listeyi verir.
     *
     * <p>Sıra: net ortalaması azalan; eşitlikte deneme sayısı çok olan; yine eşitse ad
     * (deterministik olsun diye — aynı veri her zaman aynı sırayı üretir, APP-01 §2.7).</p>
     */
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<RankingEntryDto> getRanking() {
        AppUser bakan = securityUtils.getCurrentUser();
        if (bakan == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Oturum bulunamadı veya geçersiz.");
        }

        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT ar.student_id, AVG(es.total_score), COUNT(es.id) "
                        + "FROM exam_summaries es "
                        + "JOIN analysis_reports ar ON es.report_id = ar.id "
                        + "WHERE ar.status = 'APPROVED' AND es.total_score IS NOT NULL "
                        + "GROUP BY ar.student_id")
                .getResultList();
        if (rows.isEmpty()) return List.of();

        record Satir(UUID studentId, String fullName, double average, int examCount) {}
        List<Satir> satirlar = new ArrayList<>();
        for (Object[] r : rows) {
            UUID studentId = (UUID) r[0];
            double ortalama = Math.round(((Number) r[1]).doubleValue() * 100.0) / 100.0;
            int deneme = ((Number) r[2]).intValue();
            String ad = entityManager.find(AppUser.class, studentId) != null
                    ? entityManager.find(AppUser.class, studentId).getFullName() : null;
            satirlar.add(new Satir(studentId, ad == null ? "" : ad, ortalama, deneme));
        }

        satirlar.sort(Comparator.comparingDouble(Satir::average).reversed()
                .thenComparing(Comparator.comparingInt(Satir::examCount).reversed())
                .thenComparing(Satir::fullName, String.CASE_INSENSITIVE_ORDER));

        List<RankingEntryDto> sonuc = new ArrayList<>();
        for (int i = 0; i < satirlar.size(); i++) {
            Satir s = satirlar.get(i);
            int sira = i + 1;
            boolean kendisi = bakan.getId().equals(s.studentId());
            boolean gercekAd = switch (bakan.getRole()) {
                case MANAGER -> true;
                case TEACHER -> membershipService.isTeacherOfStudent(bakan.getId(), s.studentId());
                case STUDENT -> kendisi;
                default -> false;
            };
            sonuc.add(new RankingEntryDto(
                    sira,
                    gercekAd ? s.fullName() : sira + ". Öğrenci",
                    s.average(),
                    s.examCount(),
                    bakan.getRole() == UserRole.STUDENT && kendisi));
        }
        return sonuc;
    }
}
