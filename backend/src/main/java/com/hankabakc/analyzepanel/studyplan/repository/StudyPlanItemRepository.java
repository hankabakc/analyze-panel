package com.hankabakc.analyzepanel.studyplan.repository;

import com.hankabakc.analyzepanel.studyplan.entity.StudyPlanItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * StudyPlanItemRepository: Çalışma planı kalemlerinin veritabanı erişim arayüzüdür.
 */
@Repository
public interface StudyPlanItemRepository extends JpaRepository<StudyPlanItem, UUID> {

    /**
     * Belirli bir plana ait tüm kalemleri getirir.
     *
     * @param planId Çalışma planı kimliği
     * @return Kalem listesi
     */
    List<StudyPlanItem> findAllByPlanId(UUID planId);
}
