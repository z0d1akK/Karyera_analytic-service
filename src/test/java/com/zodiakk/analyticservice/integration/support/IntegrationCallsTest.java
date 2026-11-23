package com.zodiakk.analyticservice.integration.support;

import com.zodiakk.analyticservice.common.exception.InsufficientDataException;
import com.zodiakk.analyticservice.common.exception.TransientIntegrationException;
import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IntegrationCallsTest {

    @Test
    void requiredValueIsReturned() {
        assertEquals("ok", IntegrationCalls.required(() -> "ok", "missing"));
    }

    @Test
    void missingValueAndNotFoundBecomeInsufficientData() {
        assertThrows(InsufficientDataException.class, () -> IntegrationCalls.required(() -> null, "missing"));
        InsufficientDataException direct = assertThrows(
                InsufficientDataException.class,
                () -> IntegrationCalls.required(() -> {
                    throw notFound();
                }, "missing")
        );
        assertEquals("Опубликованные требования не найдены", direct.getMessage());
        InsufficientDataException wrapped = assertThrows(
                InsufficientDataException.class,
                () -> IntegrationCalls.required(() -> {
                    throw new IllegalStateException("No fallback available.", notFound());
                }, "missing")
        );
        assertEquals("Опубликованные требования не найдены", wrapped.getMessage());
    }

    @Test
    void forbiddenBecomesTransient() {
        TransientIntegrationException error = assertThrows(
                TransientIntegrationException.class,
                () -> IntegrationCalls.required(() -> {
                    throw forbidden();
                }, "missing")
        );
        assertEquals("Временная ошибка интеграции", error.getMessage());
    }

    @Test
    void otherFailuresAreTransientAndOptionalCallsCollapse() {
        assertThrows(TransientIntegrationException.class,
                () -> IntegrationCalls.required(() -> { throw new IllegalStateException("down"); }, "missing"));
        assertNull(IntegrationCalls.optional(() -> { throw new IllegalStateException("down"); }));
    }

    private FeignException.Forbidden forbidden() {
        return new FeignException.Forbidden(
                "denied",
                Request.create(Request.HttpMethod.GET, "/denied", Map.of(), null, StandardCharsets.UTF_8, null),
                "{\"message\":\"Недостаточно прав\"}".getBytes(StandardCharsets.UTF_8),
                Map.of()
        );
    }

    private FeignException.NotFound notFound() {
        return new FeignException.NotFound(
                "missing",
                Request.create(Request.HttpMethod.GET, "/missing", Map.of(), null, StandardCharsets.UTF_8, null),
                "{\"message\":\"Опубликованные требования не найдены\"}".getBytes(StandardCharsets.UTF_8),
                Map.of()
        );
    }
}
