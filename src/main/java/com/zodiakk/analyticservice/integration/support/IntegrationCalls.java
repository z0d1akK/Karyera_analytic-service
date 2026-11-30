package com.zodiakk.analyticservice.integration.support;

import com.zodiakk.analyticservice.common.exception.InsufficientDataException;
import com.zodiakk.analyticservice.common.exception.TerminalIntegrationException;
import com.zodiakk.analyticservice.common.exception.TransientIntegrationException;
import feign.FeignException;

import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class IntegrationCalls {

    private static final Pattern REMOTE_MESSAGE = Pattern.compile("\"message\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

    private IntegrationCalls() {
    }

    public static <T> T required(Supplier<T> call, String missingMessage) {
        try {
            T value = call.get();

            if (value == null) {
                throw new InsufficientDataException(missingMessage);
            }

            return value;
        } catch (InsufficientDataException | TerminalIntegrationException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw mappedFailure(ex, missingMessage);
        }
    }

    public static <T> T missingAsNull(Supplier<T> call) {
        try {
            return call.get();
        } catch (InsufficientDataException | TransientIntegrationException | TerminalIntegrationException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            RuntimeException mapped = mappedFailure(ex, "missing");
            if (mapped instanceof InsufficientDataException) {
                return null;
            }
            throw mapped;
        }
    }

    private static RuntimeException mappedFailure(RuntimeException error, String missingMessage) {
        FeignException clientError = clientError(error);
        if (clientError != null) {
            int status = clientError.status();
            if (status == 404 || status == 400) {
                return new InsufficientDataException(remoteMessage(clientError, missingMessage));
            }
            if (status == 401 || status == 403) {
                return new TerminalIntegrationException(
                        remoteMessage(clientError, "Ошибка авторизации интеграции"),
                        clientError
                );
            }
            return new TransientIntegrationException("Временная ошибка интеграции", clientError);
        }
        return new TransientIntegrationException("Временная ошибка интеграции", error);
    }

    private static FeignException clientError(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof FeignException feign && feign.status() >= 400 && feign.status() < 500) {
                return feign;
            }
            current = current.getCause();
        }
        return null;
    }

    private static String remoteMessage(FeignException error, String fallback) {
        byte[] content = error.content();
        if (content == null || content.length == 0) {
            return fallback;
        }
        Matcher matcher = REMOTE_MESSAGE.matcher(new String(content, StandardCharsets.UTF_8));
        if (!matcher.find()) {
            return fallback;
        }
        return matcher.group(1).replace("\\\"", "\"").replace("\\\\", "\\");
    }

    public static <T> T optional(Supplier<T> call) {
        try {
            return call.get();
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
