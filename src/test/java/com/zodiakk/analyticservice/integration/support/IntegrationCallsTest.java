package com.zodiakk.analyticservice.integration.support;

import com.zodiakk.analyticservice.common.exception.InsufficientDataException;
import com.zodiakk.analyticservice.common.exception.TerminalIntegrationException;
import com.zodiakk.analyticservice.common.exception.TransientIntegrationException;
import feign.FeignException;
import feign.Request;
import feign.RetryableException;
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
        InsufficientDataException badRequest = assertThrows(
                InsufficientDataException.class,
                () -> IntegrationCalls.required(() -> {
                    throw badRequest();
                }, "missing")
        );
        assertEquals("Некорректный запрос", badRequest.getMessage());
    }

    @Test
    void forbiddenAndUnauthorizedAreTerminal() {
        TerminalIntegrationException forbidden = assertThrows(
                TerminalIntegrationException.class,
                () -> IntegrationCalls.required(() -> {
                    throw forbidden();
                }, "missing")
        );
        assertEquals("Недостаточно прав", forbidden.getMessage());
        TerminalIntegrationException unauthorized = assertThrows(
                TerminalIntegrationException.class,
                () -> IntegrationCalls.required(() -> {
                    throw unauthorized();
                }, "missing")
        );
        assertEquals("Нет доступа", unauthorized.getMessage());
    }

    @Test
    void otherFailuresAreTransientAndOptionalCallsCollapse() {
        assertThrows(TransientIntegrationException.class,
                () -> IntegrationCalls.required(() -> { throw new IllegalStateException("down"); }, "missing"));
        assertThrows(TransientIntegrationException.class,
                () -> IntegrationCalls.required(() -> { throw serverError(); }, "missing"));
        assertNull(IntegrationCalls.optional(() -> { throw new IllegalStateException("down"); }));
    }

    @Test
    void missingAsNullTreatsNotFoundAsAbsentAndTimeoutsAsTransient() {
        assertNull(IntegrationCalls.missingAsNull(() -> {
            throw notFound();
        }));
        assertThrows(TransientIntegrationException.class, () -> IntegrationCalls.missingAsNull(() -> {
            throw new RetryableException(-1, "timeout", Request.HttpMethod.GET, (Long) null, request("/stats"));
        }));
        assertThrows(TransientIntegrationException.class, () -> IntegrationCalls.missingAsNull(() -> {
            throw serverError();
        }));
        assertThrows(TerminalIntegrationException.class, () -> IntegrationCalls.missingAsNull(() -> {
            throw forbidden();
        }));
    }

    private FeignException.Forbidden forbidden() {
        return new FeignException.Forbidden(
                "denied",
                request("/denied"),
                "{\"message\":\"Недостаточно прав\"}".getBytes(StandardCharsets.UTF_8),
                Map.of()
        );
    }

    private FeignException.Unauthorized unauthorized() {
        return new FeignException.Unauthorized(
                "denied",
                request("/secure"),
                "{\"message\":\"Нет доступа\"}".getBytes(StandardCharsets.UTF_8),
                Map.of()
        );
    }

    private FeignException.BadRequest badRequest() {
        return new FeignException.BadRequest(
                "bad",
                request("/bad"),
                "{\"message\":\"Некорректный запрос\"}".getBytes(StandardCharsets.UTF_8),
                Map.of()
        );
    }

    private FeignException.NotFound notFound() {
        return new FeignException.NotFound(
                "missing",
                request("/missing"),
                "{\"message\":\"Опубликованные требования не найдены\"}".getBytes(StandardCharsets.UTF_8),
                Map.of()
        );
    }

    private FeignException.InternalServerError serverError() {
        return new FeignException.InternalServerError(
                "down",
                request("/stats"),
                null,
                Map.of()
        );
    }

    private Request request(String path) {
        return Request.create(Request.HttpMethod.GET, path, Map.of(), null, StandardCharsets.UTF_8, null);
    }
}
