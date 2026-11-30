package com.zodiakk.analyticservice.screening.repository;

import com.zodiakk.analyticservice.screening.entity.TalentScreening;

import org.springframework.data.jpa.repository.*;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public interface TalentScreeningRepository extends JpaRepository<TalentScreening, UUID> {

    List<TalentScreening> findAllByReserveIdOrderByCreatedAtDesc(UUID reserveId);

    List<TalentScreening> findAllByJobId(UUID jobId);
}
