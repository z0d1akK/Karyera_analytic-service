package com.zodiakk.analyticservice.integration.consumer;

import com.zodiakk.analyticservice.common.constants.KafkaEventConstants;
import com.zodiakk.analyticservice.integration.repository.ProcessedEventRepository;
import com.zodiakk.analyticservice.projection.service.ActivityAggregateService;
import com.zodiakk.analyticservice.projection.service.ProfileProjectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InboundEventConsumerTest {

    @Mock
    private ProcessedEventRepository processedEventRepository;

    @Mock
    private ProfileProjectionService profileProjectionService;

    @Mock
    private ActivityAggregateService activityAggregateService;

    private InboundEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new InboundEventConsumer(
                new JsonMapper(),
                processedEventRepository,
                profileProjectionService,
                activityAggregateService
        );
    }

    @Test
    void failedApplyAllowsRetryOfSameEvent() {
        UUID eventId = UUID.randomUUID();
        UUID employeeId = UUID.randomUUID();
        String message = """
                {"eventId":"%s","aggregateId":"%s","eventType":"%s","aggregateType":"EMPLOYEE","eventVersion":1,"occurredAt":"2026-10-21T12:00:00Z","payload":{"employeeId":"%s"}}
                """.formatted(eventId, employeeId, KafkaEventConstants.EMPLOYEE_SKILL_UPDATED, employeeId);
        AtomicInteger applies = new AtomicInteger();
        when(processedEventRepository.registerIfAbsent(eventId)).thenReturn(1);
        doAnswer(invocation -> {
            if (applies.getAndIncrement() == 0) {
                throw new IllegalStateException("projection down");
            }
            return 1;
        }).when(profileProjectionService).markEmployeeStale(employeeId);

        assertThrows(IllegalStateException.class, () -> consumer.consume(message));
        verify(processedEventRepository).deleteById(eventId);
        assertEquals(1, applies.get());

        consumer.consume(message);
        assertEquals(2, applies.get());
        verify(processedEventRepository, times(1)).deleteById(eventId);
    }
}
