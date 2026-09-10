package com.hankabakc.analyzepanel.psychtest.controller;

import com.hankabakc.analyzepanel.core.model.ApiResponse;
import com.hankabakc.analyzepanel.psychtest.dto.AssignPsychTestRequest;
import com.hankabakc.analyzepanel.psychtest.dto.AssignPsychTestResponse;
import com.hankabakc.analyzepanel.psychtest.dto.MyPsychTestAssignmentResponse;
import com.hankabakc.analyzepanel.psychtest.dto.PsychTestResultResponse;
import com.hankabakc.analyzepanel.psychtest.dto.PsychTestScaleInfoDto;
import com.hankabakc.analyzepanel.psychtest.dto.PsychTestSubmitResponse;
import com.hankabakc.analyzepanel.psychtest.dto.SubmitPsychTestRequest;
import com.hankabakc.analyzepanel.psychtest.service.PsychTestService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * PsychTestController: Psikolojik testler (STAI vb.) REST API uç noktaları.
 * 
 * Güvenlik ve Mimari Standartlar:
 * - ENG-07: REST API Tasarımı ve Versiyonlama (/api/v1/).
 * - ENG-11 §3.1: IDOR / BOLA yetkilendirme kontrolleri servis katmanında sıkı biçimde uygulanır.
 * - APP-03 §4: Özel Nitelikli Kişisel Veri Açık İstisnası.
 * - Tüm yanıtlar standart ApiResponse<T> zarfı içinde sunulur.
 */
@RestController
@RequestMapping("/api/v1/psych-tests")
public class PsychTestController {

    private final PsychTestService psychTestService;

    public PsychTestController(PsychTestService psychTestService) {
        this.psychTestService = psychTestService;
    }

    /**
     * POST /api/v1/psych-tests/assignments
     * Yöneticinin öğrencilere test atamasını sağlar.
     */
    @PostMapping("/assignments")
    public ResponseEntity<ApiResponse<AssignPsychTestResponse>> assignTest(
            @RequestBody AssignPsychTestRequest request) {
        AssignPsychTestResponse response = psychTestService.assignTest(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Test atama işlemi tamamlandı."));
    }

    /**
     * GET /api/v1/psych-tests/my-assignments
     * Öğrencinin kendisine atanan testleri listeler.
     * Puan alanları öğrenciye dönülmez (APP-03 §4).
     */
    @GetMapping("/my-assignments")
    public ResponseEntity<ApiResponse<List<MyPsychTestAssignmentResponse>>> getMyAssignments() {
        List<MyPsychTestAssignmentResponse> assignments = psychTestService.getMyAssignments();
        return ResponseEntity.ok(ApiResponse.success(assignments, "Test atamaları başarıyla getirildi."));
    }

    /**
     * GET /api/v1/psych-tests/items?testCode=STAI
     * Ölçek madde metinlerini ve seçeneklerini döndürür.
     * Yalnızca açık ataması olan öğrenci veya yönetici erişebilir.
     */
    @GetMapping("/items")
    public ResponseEntity<ApiResponse<PsychTestScaleInfoDto>> getScaleItems(
            @RequestParam(name = "testCode", defaultValue = "STAI") String testCode) {
        PsychTestScaleInfoDto scaleInfo = psychTestService.getScaleItems(testCode);
        return ResponseEntity.ok(ApiResponse.success(scaleInfo, "Ölçek maddeleri başarıyla getirildi."));
    }

    /**
     * POST /api/v1/psych-tests/assignments/{id}/submit
     * Öğrencinin testi doldurup göndermesini sağlar.
     * Sunucu tarafında puanlanır; öğrenciye puan dönülmez.
     */
    @PostMapping("/assignments/{id}/submit")
    public ResponseEntity<ApiResponse<PsychTestSubmitResponse>> submitTest(
            @PathVariable UUID id,
            @RequestBody SubmitPsychTestRequest request) {
        PsychTestSubmitResponse response = psychTestService.submitTest(id, request);
        return ResponseEntity.ok(ApiResponse.success(response, "Test başarıyla teslim edildi."));
    }

    /**
     * GET /api/v1/psych-tests/results
     * Yöneticinin tüm test sonuçlarını puanlarıyla birlikte listelemesini sağlar.
     */
    @GetMapping("/results")
    public ResponseEntity<ApiResponse<List<PsychTestResultResponse>>> getAllResults() {
        List<PsychTestResultResponse> results = psychTestService.getAllResults();
        return ResponseEntity.ok(ApiResponse.success(results, "Tüm test sonuçları başarıyla getirildi."));
    }

    /**
     * GET /api/v1/psych-tests/results/student/{studentId}
     * Belirli bir öğrencinin test sonuçlarını listeler.
     * Yönetici tüm öğrencileri, öğretmen yalnızca eşleştiği öğrencileri görebilir (APP-03 §3).
     * Öğrenci bu uca erişemez (403).
     */
    @GetMapping("/results/student/{studentId}")
    public ResponseEntity<ApiResponse<List<PsychTestResultResponse>>> getStudentResults(
            @PathVariable UUID studentId) {
        List<PsychTestResultResponse> results = psychTestService.getStudentResults(studentId);
        return ResponseEntity.ok(ApiResponse.success(results, "Öğrenci test sonuçları başarıyla getirildi."));
    }
}
