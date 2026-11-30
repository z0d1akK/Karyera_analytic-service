package com.zodiakk.analyticservice.projection.repository;

import com.zodiakk.analyticservice.projection.entity.EmployeeAnalyticsProfile;

import org.springframework.data.jpa.repository.*;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public interface EmployeeAnalyticsProfileRepository extends JpaRepository<EmployeeAnalyticsProfile, UUID> {
}
