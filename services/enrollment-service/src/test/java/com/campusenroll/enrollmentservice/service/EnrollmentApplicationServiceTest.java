package com.campusenroll.enrollmentservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.campusenroll.enrollmentservice.client.AcademicClient;
import com.campusenroll.enrollmentservice.client.CourseSchedule;
import com.campusenroll.enrollmentservice.client.EnrollmentCandidate;
import com.campusenroll.enrollmentservice.client.StudentEligibilityClient;
import com.campusenroll.enrollmentservice.domain.EnrollmentRecord;
import com.campusenroll.enrollmentservice.domain.EnrollmentRequestRecord;
import com.campusenroll.enrollmentservice.messaging.EnrollmentTask;
import com.campusenroll.enrollmentservice.messaging.RabbitEnrollmentPublisher;
import com.campusenroll.enrollmentservice.repository.EnrollmentRepository;
import com.campusenroll.enrollmentservice.support.EnrollmentBusinessException;
import com.campusenroll.enrollmentservice.support.EnrollmentDependencyException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class EnrollmentApplicationServiceTest {

    @Mock private com.campusenroll.enrollmentservice.messaging.EnrollmentCompletionReplies replies;
    @Mock private EnrollmentRepository repository;
    @Mock private StudentEligibilityClient studentClient;
    @Mock private EnrollmentOutbox outbox;
    @Mock private AcademicClient academicClient;
    @Mock private RedisReservationService redisReservationService;
    @Mock private RabbitEnrollmentPublisher enrollmentPublisher;
    @Mock private TransactionTemplate transactionTemplate;

    private EnrollmentApplicationService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        TransactionStatus transactionStatus = mock(TransactionStatus.class);
        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<Object> callback = invocation.getArgument(0);
            return callback.doInTransaction(transactionStatus);
        });
        service = new EnrollmentApplicationService(
                repository, studentClient, academicClient, redisReservationService,
                enrollmentPublisher, transactionTemplate, replies, outbox);
        lenient().when(outbox.lockState(anyString())).thenReturn(
                EnrollmentOutbox.DispatchState.NEW, EnrollmentOutbox.DispatchState.PREPARED);
        lenient().when(outbox.matches(anyString(), any())).thenReturn(true);
    }

    @Test
    void TestEnrollEligibleStudentPublishesPendingTask() {
        EnrollmentCandidate candidate = candidate();
        EnrollmentRequestRecord pending = request("ENROLL", "PENDING", null, null);
        prepareNewEnrollment(candidate, pending);

        var response = service.enroll(1L, "key-1", 20L);

        assertThat(response.status()).isEqualTo("PENDING");
        verify(studentClient).requireEligible(1L);
        org.mockito.Mockito.verifyNoInteractions(replies);
        verify(redisReservationService).reserve(candidate, 1L, "request-1");
        ArgumentCaptor<EnrollmentTask> taskCaptor = ArgumentCaptor.forClass(EnrollmentTask.class);
        verify(enrollmentPublisher).publish(taskCaptor.capture());
        assertThat(taskCaptor.getValue().requestId()).isEqualTo("request-1");
        assertThat(taskCaptor.getValue().schedules()).isEqualTo(candidate.schedules());
        verify(academicClient, never()).reserve(anyLong());
        verify(repository, never()).createEnrollment(anyLong(), anyLong(), anyLong(), anyLong(), any());
        verify(repository, never()).markRequestSuccess(anyLong());
    }

    @Test
    void TestDuplicateEnrollmentPersistsFailureWithoutPublishing() {
        EnrollmentRequestRecord pending = request("ENROLL", "PENDING", null, null);
        EnrollmentRequestRecord failed = request("ENROLL", "FAILED", "40910", "Course is already enrolled");
        when(repository.findRequestByIdempotency(1L, "key-1")).thenReturn(Optional.empty());
        when(repository.createRequest(anyString(), anyString(), anyLong(), anyLong(), anyLong(), anyLong(), anyString()))
                .thenReturn(pending);
        when(repository.lockRequest(100L)).thenReturn(Optional.of(pending));
        when(repository.findActiveEnrollment(1L, 20L)).thenReturn(Optional.of(enrollment("ENROLLED")));
        when(repository.findRequestByRequestId("request-1")).thenReturn(Optional.of(failed));

        assertThatThrownBy(() -> service.enroll(1L, "key-1", 20L))
                .isInstanceOfSatisfying(EnrollmentBusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo(40910));

        verify(repository).markRequestFailed(100L, 40910, "Course is already enrolled");
        verify(redisReservationService, never()).reserve(any(), anyLong(), anyString());
        verify(enrollmentPublisher, never()).publish(any());
    }

    @Test
    void TestScheduleConflictPersistsFailureWithoutPublishing() {
        EnrollmentCandidate candidate = candidate();
        EnrollmentRequestRecord pending = request("ENROLL", "PENDING", null, null);
        EnrollmentRequestRecord failed = request(
                "ENROLL", "FAILED", "40913", "Course schedule conflicts with an existing enrollment");
        when(repository.findRequestByIdempotency(1L, "key-1")).thenReturn(Optional.empty());
        when(academicClient.findCandidate(20L)).thenReturn(candidate);
        when(repository.createRequest(anyString(), anyString(), anyLong(), anyLong(), anyLong(), anyLong(), anyString()))
                .thenReturn(pending);
        when(repository.lockRequest(100L)).thenReturn(Optional.of(pending));
        when(repository.findActiveEnrollment(1L, 20L)).thenReturn(Optional.empty());
        when(repository.hasScheduleConflict(1L, 30L, candidate.schedules())).thenReturn(true);
        when(repository.findRequestByRequestId("request-1")).thenReturn(Optional.of(failed));

        assertThatThrownBy(() -> service.enroll(1L, "key-1", 20L))
                .isInstanceOfSatisfying(EnrollmentBusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo(40913));

        verify(redisReservationService, never()).reserve(any(), anyLong(), anyString());
        verify(enrollmentPublisher, never()).publish(any());
    }

    @Test
    void TestPendingIdempotentReplaySkipsRepublish() {
        EnrollmentRequestRecord pending = request("ENROLL", "PENDING", null, null);
        when(repository.findRequestByIdempotency(1L, "key-1")).thenReturn(Optional.of(pending));

        var response = service.enroll(1L, "key-1", 20L);

        assertThat(response.requestId()).isEqualTo("request-1");
        assertThat(response.status()).isEqualTo("PENDING");
        verify(studentClient, never()).requireEligible(anyLong());
        verify(academicClient, never()).findCandidate(anyLong());
        verify(enrollmentPublisher, never()).publish(any());
    }

    @Test
    void TestIdempotencyKeyWithDifferentActionIsRejected() {
        EnrollmentRequestRecord success = request("DROP", "SUCCESS", null, null);
        when(repository.findRequestByIdempotency(1L, "key-1")).thenReturn(Optional.of(success));

        assertThatThrownBy(() -> service.enroll(1L, "key-1", 20L))
                .isInstanceOfSatisfying(EnrollmentBusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo(40915));
    }

    @Test
    void uncertainPublishKeepsReservationAndDurableRetry() {
        var pending = request("ENROLL", "PENDING", null, null);
        prepareNewEnrollment(candidate(), pending);
        doThrow(new EnrollmentDependencyException("unavailable")).when(enrollmentPublisher).publish(any());
        assertThat(service.enroll(1L, "key-1", 20L).status()).isEqualTo("PENDING");
        verify(outbox).append(pending, candidate(), null);
        verify(outbox).defer(eq("request-1"), any());
        verify(outbox, never()).complete(anyString());
        verify(redisReservationService, never()).release(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    void lateDropCannotRemoveReactivatedRow() {
        var pending = request("DROP", "PENDING", null, null);
        when(repository.findRequestByIdempotency(1L, "old")).thenReturn(Optional.of(pending));
        when(repository.lockRequest(100L)).thenReturn(Optional.of(pending));
        when(repository.findActiveEnrollment(1L,20L)).thenReturn(Optional.of(enrollment("ENROLLED")));
        when(outbox.matches(eq("request-1"),any())).thenReturn(false);
        when(repository.findRequestByRequestId("request-1")).thenReturn(Optional.of(pending));
        assertThatThrownBy(() -> service.drop(1L,"old",20L)).isInstanceOf(EnrollmentBusinessException.class);
        verify(repository, never()).dropEnrollment(anyLong());
        org.mockito.Mockito.verifyNoInteractions(academicClient, redisReservationService);
    }

    @Test
    void TestDropActiveEnrollmentRemainsSynchronous() {
        EnrollmentRecord active = enrollment("ENROLLED");
        EnrollmentRequestRecord pending = request("DROP", "PENDING", null, null);
        EnrollmentRequestRecord success = request("DROP", "SUCCESS", null, null);
        when(repository.findRequestByIdempotency(1L, "drop-1")).thenReturn(Optional.empty());
        when(repository.findActiveEnrollment(1L, 20L)).thenReturn(Optional.of(active));
        when(repository.createRequest(anyString(), eq("drop-1"), eq(1L), eq(20L), eq(10L), eq(30L), eq("DROP")))
                .thenReturn(pending);
        when(repository.lockRequest(100L)).thenReturn(Optional.of(pending));
        when(repository.findRequestByRequestId("request-1")).thenReturn(Optional.of(success));

        var response = service.drop(1L, "drop-1", 20L);

        assertThat(response.status()).isEqualTo("SUCCESS");
        verify(academicClient).release(10L, "enroll-request-0");
        verify(redisReservationService).release(20L, 10L, 1L, "enroll-request-0");
        verify(repository).dropEnrollment(200L);
        verify(enrollmentPublisher, never()).publish(any());
    }

    @Test
    void dropCapacityFailureDoesNotTouchRedis() {
        EnrollmentRecord active = enrollment("ENROLLED");
        EnrollmentRequestRecord pending = request("DROP", "PENDING", null, null);
        EnrollmentRequestRecord failed = request("DROP", "FAILED", "40917", "Capacity release underflow");
        when(repository.findRequestByIdempotency(1L, "drop-1")).thenReturn(Optional.empty());
        when(repository.findActiveEnrollment(1L, 20L)).thenReturn(Optional.of(active));
        when(repository.createRequest(anyString(), anyString(), anyLong(), anyLong(), anyLong(), anyLong(), anyString()))
                .thenReturn(pending);
        when(repository.lockRequest(100L)).thenReturn(Optional.of(pending));
        when(repository.findRequestByRequestId("request-1")).thenReturn(Optional.of(failed));

        doThrow(new EnrollmentBusinessException(40917, "Capacity release underflow"))
                .when(academicClient).release(10L, "enroll-request-0");

        assertThatThrownBy(() -> service.drop(1L, "drop-1", 20L))
                .isInstanceOfSatisfying(EnrollmentBusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo(40917));

        org.mockito.Mockito.verifyNoInteractions(redisReservationService);
        verify(repository, never()).dropEnrollment(anyLong());
    }

    @Test
    void optInReturnsCommittedEnrollmentForSpecifiedOffering() {
        var pending = request("ENROLL", "PENDING", null, null);
        var completed = request("ENROLL", "SUCCESS", null, null);
        var latch = new java.util.concurrent.CountDownLatch(0);
        prepareNewEnrollment(candidate(), pending, 10L);
        when(replies.register("request-1")).thenReturn(latch);
        when(replies.observed(latch)).thenReturn(true);
        when(repository.findRequestByRequestId("request-1")).thenReturn(Optional.of(completed));

        var response = service.enroll(1L, "key-1", 20L, 10L, true);

        assertThat(response.status()).isEqualTo("SUCCESS");
        assertThat(response.offeringId()).isEqualTo(10L);
        verify(enrollmentPublisher).publish(any());
        verify(replies).unregister("request-1", latch);
    }

    @Test
    void optInTimeoutLeavesPendingRequestAvailableForPolling() {
        var pending = request("ENROLL", "PENDING", null, null);
        var completed = request("ENROLL", "SUCCESS", null, null);
        var latch = new java.util.concurrent.CountDownLatch(1);
        prepareNewEnrollment(candidate(), pending);
        when(replies.register("request-1")).thenReturn(latch);
        when(repository.findRequestByRequestId("request-1")).thenReturn(Optional.of(completed));

        var response = service.enroll(1L, "key-1", 20L, null, true);

        assertThat(response.status()).isEqualTo("PENDING");
        verify(replies).observed(latch);
        verify(replies).unregister("request-1", latch);
        verify(repository, never()).findRequestByRequestId("request-1");
        assertThat(service.findRequest(1L, response.requestId()).status()).isEqualTo("SUCCESS");
    }

    private void prepareNewEnrollment(EnrollmentCandidate candidate, EnrollmentRequestRecord pending) {
        prepareNewEnrollment(candidate, pending, null);
    }

    private void prepareNewEnrollment(EnrollmentCandidate candidate, EnrollmentRequestRecord pending, Long offeringId) {
        when(repository.findRequestByIdempotency(1L, "key-1")).thenReturn(Optional.empty());
        if (offeringId == null) {
            when(academicClient.findCandidate(20L)).thenReturn(candidate);
        } else {
            when(academicClient.findOffering(20L, offeringId)).thenReturn(candidate);
        }
        when(repository.createRequest(anyString(), anyString(), anyLong(), anyLong(), anyLong(), anyLong(), anyString()))
                .thenReturn(pending);
        when(repository.lockRequest(100L)).thenReturn(Optional.of(pending));
        when(repository.findActiveEnrollment(1L, 20L)).thenReturn(Optional.empty());
        when(repository.hasScheduleConflict(1L, 30L, candidate.schedules())).thenReturn(false);
    }

    private static EnrollmentCandidate candidate() {
        return new EnrollmentCandidate(
                20L, 10L, 30L, 1, 3, 4,
                List.of(new CourseSchedule(1, 1, 2, 1, 16)));
    }

    private static EnrollmentRecord enrollment(String status) {
        return new EnrollmentRecord(
                200L, 1L, 20L, 10L, 30L, "enroll-request-0", status,
                LocalDateTime.of(2026, 9, 1, 10, 0), null);
    }

    private static EnrollmentRequestRecord request(
            String action, String status, String failureCode, String failureMessage) {
        return new EnrollmentRequestRecord(
                100L, "request-1", "key-1", 1L, 20L, 10L, 30L,
                action, status, failureCode, failureMessage,
                LocalDateTime.of(2026, 9, 1, 10, 0),
                "PENDING".equals(status) ? null : LocalDateTime.of(2026, 9, 1, 10, 1));
    }
}
