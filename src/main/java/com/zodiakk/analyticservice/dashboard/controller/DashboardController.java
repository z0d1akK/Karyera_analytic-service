package com.zodiakk.analyticservice.dashboard.controller;

import com.zodiakk.analyticservice.dashboard.dto.CareerReadinessDashboardDto;
import com.zodiakk.analyticservice.dashboard.dto.DashboardGrain;
import com.zodiakk.analyticservice.dashboard.dto.DashboardOverviewDto;
import com.zodiakk.analyticservice.dashboard.dto.DepartmentDashboardDto;
import com.zodiakk.analyticservice.dashboard.dto.DevelopmentDashboardDto;
import com.zodiakk.analyticservice.dashboard.dto.DevelopmentDynamicsDto;
import com.zodiakk.analyticservice.dashboard.dto.ProjectActivityDashboardDto;
import com.zodiakk.analyticservice.dashboard.dto.SkillDeficitDashboardDto;
import com.zodiakk.analyticservice.dashboard.service.DashboardService;
import com.zodiakk.analyticservice.security.access.AnalyticsAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/analytics")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    private final AnalyticsAccessService accessService;

    @PreAuthorize("@analyticsAccess.canViewDashboard()")
    @GetMapping("/dashboard/overview")
    public DashboardOverviewDto overview() {
        return dashboardService.overview();
    }

    @PreAuthorize("@analyticsAccess.canViewDashboard()")
    @GetMapping("/dashboard/skills")
    public SkillDeficitDashboardDto skills() {
        return dashboardService.skills();
    }

    @PreAuthorize("@analyticsAccess.canViewDashboard()")
    @GetMapping("/dashboard/skill-deficits")
    public SkillDeficitDashboardDto skillDeficits() {
        return dashboardService.skillsTop();
    }

    @PreAuthorize("@analyticsAccess.canViewDashboard()")
    @GetMapping("/dashboard/departments")
    public DepartmentDashboardDto departments() {
        return dashboardService.departments();
    }

    @PreAuthorize("@analyticsAccess.canViewDashboard()")
    @GetMapping("/dashboard/career-readiness")
    public CareerReadinessDashboardDto readiness() {
        return dashboardService.readiness();
    }

    @PreAuthorize("@analyticsAccess.canViewDashboard()")
    @GetMapping("/dashboard/development")
    public DevelopmentDashboardDto development(
            @RequestParam(defaultValue = "MONTH") DashboardGrain grain,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodTo
    ) {
        return dashboardService.development(grain, periodFrom, periodTo);
    }

    @PreAuthorize("@analyticsAccess.canViewDashboard()")
    @GetMapping("/dashboard/project-activity")
    public ProjectActivityDashboardDto projectActivity(
            @RequestParam(defaultValue = "MONTH") DashboardGrain grain,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodTo
    ) {
        return dashboardService.projectActivity(grain, periodFrom, periodTo);
    }

    @GetMapping("/employees/{id}/development-dynamics")
    public DevelopmentDynamicsDto dynamics(
            @PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodTo
    ) {
        accessService.requireSelfOrManager(id);
        return dashboardService.dynamics(id, periodFrom, periodTo);
    }
}
