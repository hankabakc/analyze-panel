package com.hankabakc.analyzepanel.psychtest.service;

import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.core.security.SecurityUtils;
import com.hankabakc.analyzepanel.membership.service.MembershipService;
import com.hankabakc.analyzepanel.psychtest.dto.AssignPsychTestRequest;
import com.hankabakc.analyzepanel.psychtest.dto.AssignPsychTestResponse;
import com.hankabakc.analyzepanel.psychtest.dto.MyPsychTestAssignmentResponse;
import com.hankabakc.analyzepanel.psychtest.dto.PsychTestAnswerItemDto;
import com.hankabakc.analyzepanel.psychtest.dto.PsychTestResultResponse;
import com.hankabakc.analyzepanel.psychtest.dto.PsychTestScaleInfoDto;
import com.hankabakc.analyzepanel.psychtest.dto.PsychTestSubmitResponse;
import com.hankabakc.analyzepanel.psychtest.dto.SubmitPsychTestRequest;
import com.hankabakc.analyzepanel.psychtest.entity.PsychTestAssignment;
import com.hankabakc.analyzepanel.psychtest.entity.PsychTestResponse;
import com.hankabakc.analyzepanel.psychtest.entity.PsychTestStatus;
import com.hankabakc.analyzepanel.psychtest.repository.PsychTestAssignmentRepository;
import com.hankabakc.analyzepanel.psychtest.repository.PsychTestResponseRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * PsychTestService: Psikolojik ölçeklerin (STAI) atama, doldurma, puanlama ve sonuç görüntüleme
 * iş mantığını merkezi olarak yönetir.
 * 
 * Güvenlik ve Gizlilik Prensipleri:
 * - APP-03 §4: Özel Nitelikli Veri (Ruh Sağlığı/Kaygı Ölçeği) Açık İstisnası.
 * - Yalnızca YÖNETİCİ test atayabilir.
 * - Öğrenci kendi puanlarını asla göremez (puansız DTO'lar iletilir).
 * - Öğretmen yalnızca eşleştiği öğrencilerin sonuçlarını görebilir.
 * - APP-01 §2.1: Puanlama sunucu tarafında yapılır.
 */
@Service
public class PsychTestService {

    private final PsychTestAssignmentRepository assignmentRepository;
    private final PsychTestResponseRepository responseRepository;
    private final AppUserRepository appUserRepository;
    private final MembershipService membershipService;
    private final SecurityUtils securityUtils;
    private final StaiScaleDefinition staiScaleDefinition;

    public PsychTestService(PsychTestAssignmentRepository assignmentRepository,
                            PsychTestResponseRepository responseRepository,
                            AppUserRepository appUserRepository,
                            MembershipService membershipService,
                            SecurityUtils securityUtils,
                            StaiScaleDefinition staiScaleDefinition) {
        this.assignmentRepository = assignmentRepository;
        this.responseRepository = responseRepository;
        this.appUserRepository = appUserRepository;
        this.membershipService = membershipService;
        this.securityUtils = securityUtils;
        this.staiScaleDefinition = staiScaleDefinition;
    }

    /**
     * assignTest: Yöneticinin öğrencilere STAI ölçeği atamasını sağlar.
     * Açık (PENDING) ataması bulunan öğrenciler atlanır, mükerrer açık atama engellenir.
     */
    @Transactional
    public AssignPsychTestResponse assignTest(AssignPsychTestRequest request) {
        AppUser currentUser = securityUtils.getCurrentUser();
        if (currentUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Oturum bulunamadı veya geçersiz.");
        }

        if (currentUser.getRole() != UserRole.MANAGER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Yalnızca yöneticiler psikolojik ölçek atayabilir.");
        }

        if (request.testCode() == null || !request.testCode().equalsIgnoreCase(StaiScaleDefinition.TEST_CODE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz test kodu: " + request.testCode());
        }

        if (request.studentIds() == null || request.studentIds().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "En az bir öğrenci seçilmelidir.");
        }

        List<UUID> assignedStudentIds = new ArrayList<>();
        List<UUID> skippedStudentIds = new ArrayList<>();

        for (UUID studentId : request.studentIds()) {
            AppUser student = appUserRepository.findById(studentId).orElse(null);
            if (student == null || student.getRole() != UserRole.STUDENT) {
                skippedStudentIds.add(studentId);
                continue;
            }

            // Açık (PENDING) atama kontrolü: Zaten açık ataması varsa yenisi oluşturulmaz
            boolean hasPending = assignmentRepository.existsByStudentIdAndTestCodeAndStatus(
                    studentId,
                    StaiScaleDefinition.TEST_CODE,
                    PsychTestStatus.PENDING
            );

            if (hasPending) {
                skippedStudentIds.add(studentId);
            } else {
                PsychTestAssignment assignment = new PsychTestAssignment(
                        UUID.randomUUID(),
                        StaiScaleDefinition.TEST_CODE,
                        studentId,
                        currentUser.getId(),
                        Instant.now(),
                        PsychTestStatus.PENDING
                );
                assignmentRepository.save(assignment);
                assignedStudentIds.add(studentId);
            }
        }

        String message = String.format("%d öğrenciye test atandı, %d öğrenci atlandı.",
                assignedStudentIds.size(), skippedStudentIds.size());

        return new AssignPsychTestResponse(assignedStudentIds, skippedStudentIds, message);
    }

    /**
     * getMyAssignments: Öğrencinin kendisine atanan testleri listeler.
     * APP-03 §4: Öğrenciye kesinlikle puan dönülmez (MyPsychTestAssignmentResponse puansızdır).
     */
    @Transactional(readOnly = true)
    public List<MyPsychTestAssignmentResponse> getMyAssignments() {
        AppUser currentUser = securityUtils.getCurrentUser();
        if (currentUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Oturum bulunamadı veya geçersiz.");
        }

        if (currentUser.getRole() != UserRole.STUDENT) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Yalnızca öğrenciler kendi test atamalarını görüntüleyebilir.");
        }

        List<PsychTestAssignment> assignments = assignmentRepository.findAllByStudentIdOrderByAssignedAtDesc(currentUser.getId());

        return assignments.stream()
                .map(a -> new MyPsychTestAssignmentResponse(
                        a.getId(),
                        a.getTestCode(),
                        StaiScaleDefinition.TEST_TITLE,
                        a.getAssignedAt(),
                        a.getStatus().name(),
                        a.getCompletedAt()
                ))
                .toList();
    }

    /**
     * getScaleItems: Test maddelerini ve seçeneklerini döner.
     * Yalnızca açık ataması olan öğrenci veya yönetici çekebilir.
     */
    @Transactional(readOnly = true)
    public PsychTestScaleInfoDto getScaleItems(String testCode) {
        AppUser currentUser = securityUtils.getCurrentUser();
        if (currentUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Oturum bulunamadı veya geçersiz.");
        }

        if (testCode == null || !testCode.equalsIgnoreCase(StaiScaleDefinition.TEST_CODE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz test kodu: " + testCode);
        }

        if (currentUser.getRole() == UserRole.MANAGER) {
            return staiScaleDefinition.getScaleInfo();
        }

        if (currentUser.getRole() == UserRole.STUDENT) {
            boolean hasPending = assignmentRepository.existsByStudentIdAndTestCodeAndStatus(
                    currentUser.getId(),
                    StaiScaleDefinition.TEST_CODE,
                    PsychTestStatus.PENDING
            );
            if (!hasPending) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bu ölçeğin maddelerini görüntülemek için aktif bir atamanız bulunmalıdır.");
            }
            return staiScaleDefinition.getScaleInfo();
        }

        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bu işlem için yetkiniz bulunmamaktadır.");
    }

    /**
     * submitTest: Öğrencinin ölçeği 40 cevapla tamamlayıp teslim etmesini sağlar.
     * Sunucu tarafında puanlama yapılır (APP-01 §2.1).
     * Öğrenciye puan dönülmez (APP-03 §4).
     */
    @Transactional
    public PsychTestSubmitResponse submitTest(UUID assignmentId, SubmitPsychTestRequest request) {
        AppUser currentUser = securityUtils.getCurrentUser();
        if (currentUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Oturum bulunamadı veya geçersiz.");
        }

        PsychTestAssignment assignment = assignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Test ataması bulunamadı."));

        // Sahiplik ve rol kontrolü (ENG-11 §3.1)
        if (currentUser.getRole() != UserRole.STUDENT || !assignment.getStudentId().equals(currentUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sadece kendinize ait test atamasını doldurabilirsiniz.");
        }

        // Durum kontrolü: Zaten tamamlanmışsa tekrar doldurulamaz
        if (assignment.getStatus() == PsychTestStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bu test daha önce tamamlanmıştır ve tekrar gönderilemez.");
        }

        // Cevapların doğrulanması: 40 maddenin tamamı eksiksiz olmalı, cevaplar 1..4 arasında olmalı
        if (request == null || request.answers() == null || request.answers().size() != 40) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tüm soruların (40 madde) eksiksiz cevaplanması zorunludur.");
        }

        Map<Integer, Integer> answersMap = new HashMap<>(40);
        for (PsychTestAnswerItemDto ans : request.answers()) {
            if (ans.itemNo() < 1 || ans.itemNo() > 40) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz madde numarası: " + ans.itemNo());
            }
            if (ans.answer() < 1 || ans.answer() > 4) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ans.itemNo() + ". madde için cevap 1 ile 4 arasında olmalıdır.");
            }
            if (answersMap.containsKey(ans.itemNo())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ans.itemNo() + ". madde birden fazla kez cevaplanamaz.");
            }
            answersMap.put(ans.itemNo(), ans.answer());
        }

        if (answersMap.size() != 40) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tüm soruların (40 madde) cevaplanması zorunludur.");
        }

        // Puanların sunucuda hesaplanması (APP-01 §2.1)
        int stateScore = staiScaleDefinition.calculateStateScore(answersMap);
        int traitScore = staiScaleDefinition.calculateTraitScore(answersMap);

        // Yanıtların kaydedilmesi
        List<PsychTestResponse> responses = new ArrayList<>(40);
        for (Map.Entry<Integer, Integer> entry : answersMap.entrySet()) {
            responses.add(new PsychTestResponse(
                    UUID.randomUUID(),
                    assignment.getId(),
                    entry.getKey(),
                    entry.getValue()
            ));
        }
        responseRepository.saveAll(responses);

        // Atama durumunun güncellenmesi
        Instant now = Instant.now();
        assignment.setStatus(PsychTestStatus.COMPLETED);
        assignment.setCompletedAt(now);
        assignment.setStateScore(stateScore);
        assignment.setTraitScore(traitScore);
        assignmentRepository.save(assignment);

        return new PsychTestSubmitResponse(
                assignment.getId(),
                PsychTestStatus.COMPLETED.name(),
                now,
                "Test başarıyla tamamlandı."
        );
    }

    /**
     * getAllResults: Yöneticinin tüm öğrencilere ait test sonuçlarını ve puanlarını listelemesini sağlar.
     */
    @Transactional(readOnly = true)
    public List<PsychTestResultResponse> getAllResults() {
        AppUser currentUser = securityUtils.getCurrentUser();
        if (currentUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Oturum bulunamadı veya geçersiz.");
        }

        if (currentUser.getRole() != UserRole.MANAGER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Yalnızca yöneticiler tüm test sonuçlarını listeleyebilir.");
        }

        List<PsychTestAssignment> assignments = assignmentRepository.findAllByOrderByAssignedAtDesc();
        return mapToResultResponses(assignments);
    }

    /**
     * getStudentResults: Belirli bir öğrenciye ait test sonuçlarını döndürür.
     * Yönetici her öğrencinin sonucunu görebilir.
     * Öğretmen YALNIZCA eşleştiği öğrencinin sonucunu görebilir (APP-03 §3, ENG-11 §3.1).
     * Öğrenci test sonuçlarını sorgulayamaz (APP-03 §4).
     */
    @Transactional(readOnly = true)
    public List<PsychTestResultResponse> getStudentResults(UUID studentId) {
        AppUser currentUser = securityUtils.getCurrentUser();
        if (currentUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Oturum bulunamadı veya geçersiz.");
        }

        if (currentUser.getRole() == UserRole.STUDENT) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Öğrenciler test sonuçlarını görüntüleyemez.");
        }

        if (currentUser.getRole() == UserRole.TEACHER) {
            if (!membershipService.isTeacherOfStudent(currentUser.getId(), studentId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bu öğrencinin test sonuçlarını görüntüleme yetkiniz yok.");
            }
        } else if (currentUser.getRole() != UserRole.MANAGER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bu işlem için yetkiniz bulunmamaktadır.");
        }

        List<PsychTestAssignment> assignments = assignmentRepository.findAllByStudentIdOrderByAssignedAtDesc(studentId);
        return mapToResultResponses(assignments);
    }

    private List<PsychTestResultResponse> mapToResultResponses(List<PsychTestAssignment> assignments) {
        if (assignments.isEmpty()) {
            return List.of();
        }

        List<UUID> studentIds = assignments.stream()
                .map(PsychTestAssignment::getStudentId)
                .distinct()
                .toList();

        Map<UUID, String> studentNameMap = appUserRepository.findAllById(studentIds).stream()
                .collect(Collectors.toMap(AppUser::getId, AppUser::getFullName));

        return assignments.stream()
                .map(a -> new PsychTestResultResponse(
                        a.getId(),
                        a.getStudentId(),
                        studentNameMap.getOrDefault(a.getStudentId(), "Bilinmeyen Öğrenci"),
                        a.getTestCode(),
                        a.getStatus().name(),
                        a.getAssignedAt(),
                        a.getCompletedAt(),
                        a.getStateScore(),
                        a.getTraitScore()
                ))
                .toList();
    }
}
