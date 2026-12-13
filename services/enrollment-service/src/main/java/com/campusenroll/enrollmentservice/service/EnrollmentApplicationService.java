package com.campusenroll.enrollmentservice.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.campusenroll.enrollmentservice.api.EnrollmentRequestResponse;
import com.campusenroll.enrollmentservice.api.EnrollmentResponse;
import com.campusenroll.enrollmentservice.client.AcademicClient;
import com.campusenroll.enrollmentservice.client.EnrollmentCandidate;
import com.campusenroll.enrollmentservice.client.StudentEligibilityClient;
import com.campusenroll.enrollmentservice.domain.EnrollmentRecord;
import com.campusenroll.enrollmentservice.domain.EnrollmentRequestRecord;
import com.campusenroll.enrollmentservice.messaging.EnrollmentTask;
import com.campusenroll.enrollmentservice.messaging.EnrollmentCompletionReplies;
import org.springframework.dao.DataAccessException;
import com.campusenroll.enrollmentservice.messaging.RabbitEnrollmentPublisher;
import com.campusenroll.enrollmentservice.repository.EnrollmentRepository;
import com.campusenroll.enrollmentservice.support.EnrollmentBusinessException;
import com.campusenroll.enrollmentservice.support.EnrollmentDependencyException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class EnrollmentApplicationService {

    private static final String ENROLL = "ENROLL";
    private static final String DROP = "DROP";

    private final EnrollmentOutbox outbox;
    private final EnrollmentCompletionReplies replies;
    private final EnrollmentRepository repository;
    private final StudentEligibilityClient studentClient;
    private final AcademicClient academicClient;
    private final RedisReservationService redisReservationService;
    private final RabbitEnrollmentPublisher enrollmentPublisher;
    private final TransactionTemplate transactionTemplate;

    public EnrollmentApplicationService(
            EnrollmentRepository repository,
            StudentEligibilityClient studentClient,
            AcademicClient academicClient,
            RedisReservationService redisReservationService,
            RabbitEnrollmentPublisher enrollmentPublisher,
            TransactionTemplate transactionTemplate, EnrollmentCompletionReplies replies, EnrollmentOutbox outbox) {
        this.outbox = outbox;
        this.replies = replies;
        this.repository = repository;
        this.studentClient = studentClient;
        this.academicClient = academicClient;
        this.redisReservationService = redisReservationService;
        this.enrollmentPublisher = enrollmentPublisher;
        this.transactionTemplate = transactionTemplate;
    }

    public EnrollmentRequestResponse enroll(long studentId, String idempotencyKey, long courseId) {
        return enroll(studentId, idempotencyKey, courseId, null, false);
    }

    public EnrollmentRequestResponse enroll(long studentId, String idempotencyKey, long courseId, Long offeringId,
            boolean waitForCompletion) {
        var existing = repository.findRequestByIdempotency(studentId, idempotencyKey);
        if (existing.isPresent()) {
            validateReplay(existing.get(), ENROLL, courseId);
            if (offeringId != null && offeringId != existing.get().offeringId()) {
                throw new EnrollmentBusinessException(40915, "Idempotency key belongs to another offering");
            }
            return EnrollmentRequestResponse.from(existing.get());
        }

        studentClient.requireEligible(studentId);
        EnrollmentCandidate candidate = offeringId != null ? academicClient.findOffering(courseId, offeringId) : repository.findActiveEnrollment(studentId, courseId)
                .map(enrollment -> new EnrollmentCandidate(
                        enrollment.courseId(),
                        enrollment.offeringId(),
                        enrollment.semesterId(),
                        0, 0, 0,
                        List.of()))
                .orElseGet(() -> academicClient.findCandidate(courseId));
        Registration registration = register(
                studentId, idempotencyKey, candidate, ENROLL, null);
        validateReplay(registration.request(), ENROLL, courseId);
            if (offeringId != null && offeringId != registration.request().offeringId()) {
                throw new EnrollmentBusinessException(40915, "Idempotency key belongs to another offering");
            }
        if (!registration.created()) {
            return EnrollmentRequestResponse.from(registration.request());
        }
        var request = registration.request();
        if (!waitForCompletion) {
            return queueEnrollment(request, candidate);
        }
        var latch = replies.register(request.requestId());
        try {
            var accepted = queueEnrollment(request, candidate);
            // Dispatch has committed. The reply is only a wake-up hint. The
            // owner-checked database read remains authoritative.
            if ("PENDING".equals(accepted.status()) && replies.observed(latch)) {
                try {
                    return findRequest(studentId, request.requestId());
                } catch (DataAccessException unavailable) {
                    return accepted;
                }
            }
            return accepted;
        } finally {
            replies.unregister(request.requestId(), latch);
        }
    }

    public EnrollmentRequestResponse drop(long studentId, String idempotencyKey, long courseId) {
        var existingRequest = repository.findRequestByIdempotency(studentId, idempotencyKey);
        if (existingRequest.isPresent()) {
            validateReplay(existingRequest.get(), DROP, courseId);
            if (!"PENDING".equals(existingRequest.get().status())) {
                return EnrollmentRequestResponse.from(existingRequest.get());
            }
            return processDrop(existingRequest.get());
        }

        EnrollmentRecord enrollment = repository.findActiveEnrollment(studentId, courseId)
                .orElseThrow(() -> new EnrollmentBusinessException(40914, "Course is not currently enrolled"));
        EnrollmentCandidate candidate = new EnrollmentCandidate(
                enrollment.courseId(), enrollment.offeringId(), enrollment.semesterId(), 0, 0, 0, List.of());
        Registration registration = register(studentId, idempotencyKey, candidate, DROP, enrollment);
        validateReplay(registration.request(), DROP, courseId);
        if (!registration.created() && !"PENDING".equals(registration.request().status())) {
            return EnrollmentRequestResponse.from(registration.request());
        }
        return processDrop(registration.request());
    }

    public List<EnrollmentResponse> findEnrollments(long studentId) {
        return repository.findActiveEnrollments(studentId).stream()
                .map(EnrollmentResponse::from)
                .toList();
    }

    public EnrollmentRequestResponse findRequest(long studentId, String requestId) {
        EnrollmentRequestRecord request = repository.findRequestByRequestId(requestId)
                .filter(candidate -> candidate.studentId() == studentId)
                .orElseThrow(() -> new EnrollmentBusinessException(40400, "Enrollment request not found"));
        return EnrollmentRequestResponse.from(request);
    }

    private EnrollmentRequestResponse queueEnrollment(
            EnrollmentRequestRecord request,
            EnrollmentCandidate candidate) {
        ProcessingResult result = transactionTemplate.execute(status -> {
            EnrollmentRequestRecord locked = repository.lockRequest(request.id())
                    .orElseThrow(() -> new IllegalStateException("Enrollment request disappeared"));
            if (!"PENDING".equals(locked.status())) {
                return ProcessingResult.success(EnrollmentRequestResponse.from(locked));
            }
            var dispatch = outbox.lockState(locked.requestId());
            if (dispatch == EnrollmentOutbox.DispatchState.CONFIRMED) {
                return ProcessingResult.success(EnrollmentRequestResponse.from(locked));
            }
            try {
                if (dispatch == EnrollmentOutbox.DispatchState.NEW) {
                    repository.lockStudent(locked.studentId());
                    if (repository.findActiveEnrollment(locked.studentId(), locked.courseId()).isPresent()) {
                        releaseOwnMarker(locked);
                        return fail(locked, 40910, "Course is already enrolled");
                    }
                    if (repository.hasScheduleConflict(locked.studentId(), locked.semesterId(), candidate.schedules())) {
                        releaseOwnMarker(locked);
                        return fail(locked, 40913, "Course schedule conflicts with an existing enrollment");
                    }
                    redisReservationService.reserve(candidate, locked.studentId(), locked.requestId());
                    outbox.prepare(locked.requestId());
                }
            } catch (EnrollmentBusinessException exception) {
                return fail(locked, exception.code(), exception.getMessage());
            } catch (EnrollmentDependencyException exception) {
                // Retry an unavailable reservation store with the same owner.
                outbox.defer(locked.requestId(), exception);
            }
            return ProcessingResult.success(EnrollmentRequestResponse.from(locked));
        });
        if (result == null) {
            throw new IllegalStateException("Enrollment transaction returned no result");
        }
        if (result.failure() != null) {
            throw result.failure();
        }
        if ("PENDING".equals(result.response().status())) {
            // Commit preparation before contacting RabbitMQ. Replays after an
            // uncertain confirm never repeat the admission decision.
            transactionTemplate.execute(status -> {
                var locked = repository.lockRequest(request.id()).orElseThrow();
                if ("PENDING".equals(locked.status())
                        && outbox.lockState(locked.requestId()) == EnrollmentOutbox.DispatchState.PREPARED) {
                    try {
                        enrollmentPublisher.publish(new EnrollmentTask(
                                locked.requestId(), locked.studentId(), locked.courseId(), locked.offeringId(),
                                locked.semesterId(), candidate.schedules(), Instant.now()));
                        outbox.complete(locked.requestId());
                    } catch (EnrollmentDependencyException uncertain) {
                        outbox.defer(locked.requestId(), uncertain);
                    }
                }
                return null;
            });
        }
        return result.response();
    }

    private EnrollmentRequestResponse processDrop(EnrollmentRequestRecord request) {
        ProcessingResult result = transactionTemplate.execute(status -> {
            EnrollmentRequestRecord locked = repository.lockRequest(request.id())
                    .orElseThrow(() -> new IllegalStateException("Enrollment request disappeared"));
            if (!"PENDING".equals(locked.status())) {
                return ProcessingResult.success(EnrollmentRequestResponse.from(locked));
            }
            repository.lockStudent(locked.studentId());
            EnrollmentRecord enrollment = repository.findActiveEnrollment(locked.studentId(), locked.courseId())
                    .orElse(null);
            if (enrollment == null) {
                return fail(locked, 40914, "Course is not currently enrolled");
            }
            if (locked.offeringId() != enrollment.offeringId() || locked.semesterId() != enrollment.semesterId()
                    || !outbox.matches(locked.requestId(), enrollment)) {
                return fail(locked, 40914, "Original enrollment is no longer active");
            }
            String source = enrollment.sourceRequestId() == null
                    ? "legacy-" + enrollment.id() : enrollment.sourceRequestId();
            try {
                academicClient.release(enrollment.offeringId(), source);
            } catch (EnrollmentBusinessException exception) {
                return fail(locked, exception.code(), exception.getMessage());
            }
            // Complete forward after uncertain failures. Releasing the same
            // course reservation or Redis owner twice is a no-op.
            redisReservationService.release(enrollment.courseId(), enrollment.offeringId(), locked.studentId(), source);
            repository.dropEnrollment(enrollment.id());
            outbox.complete(locked.requestId());
            repository.markRequestSuccess(locked.id());
            return ProcessingResult.success(reload(locked.requestId()));
        });
        if (result == null) {
            throw new IllegalStateException("Drop transaction returned no result");
        }
        if (result.failure() != null) {
            throw result.failure();
        }
        return result.response();
    }

    private Registration register(
            long studentId,
            String idempotencyKey,
            EnrollmentCandidate candidate,
            String action, EnrollmentRecord target) {
        try {
            Registration registration = transactionTemplate.execute(status -> {
                // The unique (student_id, idempotency_key) index arbitrates concurrent
                // registrations. On conflict, read the winner after rollback below.
                EnrollmentRequestRecord created = repository.createRequest(
                        UUID.randomUUID().toString(),
                        idempotencyKey,
                        studentId,
                        candidate.courseId(),
                        candidate.offeringId(),
                        candidate.semesterId(),
                        action);
                outbox.append(created, candidate, target);
                return new Registration(created, true);
            });
            if (registration == null) {
                throw new IllegalStateException("Enrollment request registration returned no result");
            }
            return registration;
        } catch (DuplicateKeyException exception) {
            EnrollmentRequestRecord request = repository.findRequestByIdempotency(studentId, idempotencyKey)
                    .orElseThrow(() -> exception);
            return new Registration(request, false);
        }
    }

    private ProcessingResult fail(
            EnrollmentRequestRecord request,
            int code,
            String message) {
        repository.markRequestFailed(request.id(), code, message);
        EnrollmentRequestResponse response = reload(request.requestId());
        return ProcessingResult.failure(response, new EnrollmentBusinessException(code, message));
    }

    private EnrollmentRequestResponse reload(String requestId) {
        return repository.findRequestByRequestId(requestId)
                .map(EnrollmentRequestResponse::from)
                .orElseThrow(() -> new IllegalStateException("Enrollment request could not be reloaded"));
    }

    private void validateReplay(EnrollmentRequestRecord request, String action, long courseId) {
        if (!action.equals(request.action()) || courseId != request.courseId()) {
            throw new EnrollmentBusinessException(
                    40915,
                    "Idempotency key was already used for a different enrollment operation");
        }
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelayString = "${campus.outbox.interval-ms:1000}")
    public void recoverPending() {
        for (String id : outbox.due()) {
            try {
                var request = repository.findRequestByRequestId(id).orElseThrow();
                if (DROP.equals(request.action())) {
                    processDrop(request);
                } else {
                    queueEnrollment(request, outbox.snapshot(id));
                }
            } catch (RuntimeException failure) {
                outbox.defer(id, failure);
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("Dispatch {} deferred ({})",
                        id, failure.getClass().getSimpleName());
            }
        }
    }

    private void releaseOwnMarker(EnrollmentRequestRecord request) {
        redisReservationService.release(request.courseId(), request.offeringId(),
                request.studentId(), request.requestId());
    }

    private record Registration(EnrollmentRequestRecord request, boolean created) {
    }

    private record ProcessingResult(
            EnrollmentRequestResponse response,
            RuntimeException failure) {

        private static ProcessingResult success(EnrollmentRequestResponse response) {
            return new ProcessingResult(response, null);
        }

        private static ProcessingResult failure(
                EnrollmentRequestResponse response,
                RuntimeException failure) {
            return new ProcessingResult(response, failure);
        }
    }
}
