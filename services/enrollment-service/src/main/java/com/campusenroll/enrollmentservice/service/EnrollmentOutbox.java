package com.campusenroll.enrollmentservice.service;

import com.campusenroll.enrollmentservice.client.EnrollmentCandidate;
import com.campusenroll.enrollmentservice.domain.EnrollmentRecord;
import com.campusenroll.enrollmentservice.domain.EnrollmentRequestRecord;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
public class EnrollmentOutbox {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public EnrollmentOutbox(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    public void append(EnrollmentRequestRecord request, EnrollmentCandidate candidate, EnrollmentRecord target) {
        try {
            db.update("""
                    INSERT INTO enrollment_outbox(request_id,candidate,target_id,target_source,next_attempt)
                    VALUES (?,?,?,?,TIMESTAMPADD(SECOND,3,NOW(3)))
                    """, request.requestId(), json.writeValueAsString(candidate),
                    target == null ? null : target.id(), target == null ? null : target.sourceRequestId());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Invalid enrollment snapshot", ex);
        }
    }

    public boolean matches(String id, EnrollmentRecord current) {
        return db.queryForObject("""
                SELECT COUNT(*) FROM enrollment_outbox
                WHERE request_id=? AND target_id=? AND target_source <=> ?
                """, Integer.class, id, current.id(), current.sourceRequestId()) == 1;
    }

    public List<String> due() {
        return db.queryForList("""
                SELECT o.request_id FROM enrollment_outbox o
                JOIN enrollment_request r ON r.request_id=o.request_id
                WHERE o.confirmed_at IS NULL AND o.next_attempt<=NOW(3) AND r.status='PENDING'
                ORDER BY o.next_attempt LIMIT 32
                """, String.class);
    }

    public EnrollmentCandidate snapshot(String id) {
        try {
            return json.readValue(db.queryForObject(
                    "SELECT candidate FROM enrollment_outbox WHERE request_id=?", String.class, id),
                    EnrollmentCandidate.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Unreadable enrollment snapshot", ex);
        }
    }

    public enum DispatchState { NEW, PREPARED, CONFIRMED }

    public DispatchState lockState(String id) {
        return db.queryForObject("""
                SELECT prepared, confirmed_at IS NOT NULL AS confirmed
                FROM enrollment_outbox WHERE request_id=? FOR UPDATE
                """, (row, index) -> {
            if (row.getBoolean("confirmed")) {
                return DispatchState.CONFIRMED;
            }
            return row.getBoolean("prepared") ? DispatchState.PREPARED : DispatchState.NEW;
        }, id);
    }

    public void prepare(String id) {
        db.update("UPDATE enrollment_outbox SET prepared=TRUE WHERE request_id=?", id);
    }

    public void complete(String id) {
        db.update("""
                UPDATE enrollment_outbox SET confirmed_at=NOW(3), attempts=attempts+1,last_error=NULL
                WHERE request_id=? AND confirmed_at IS NULL
                """, id);
    }

    public void defer(String id, RuntimeException failure) {
        db.update("""
                UPDATE enrollment_outbox SET next_attempt=TIMESTAMPADD(SECOND,CAST(POW(2,LEAST(attempts,6)) AS SIGNED),NOW(3)),
                    attempts=attempts+1,last_error=? WHERE request_id=? AND confirmed_at IS NULL
                """, failure.getClass().getSimpleName(), id);
    }
}
