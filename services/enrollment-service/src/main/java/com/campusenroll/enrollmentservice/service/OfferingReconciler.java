package com.campusenroll.enrollmentservice.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Maintenance for a single offering on the shared MySQL installation only. */
@Component
@ConditionalOnProperty(name = "campus.reconcile.offering-id")
public class OfferingReconciler {
    private static final Logger LOG = LoggerFactory.getLogger(OfferingReconciler.class);
    private static final DefaultRedisScript<Long> UPDATE = new DefaultRedisScript<>("""
            local n = tonumber(ARGV[1])
            if redis.call('HLEN',KEYS[1]) ~= n then return 0 end
            for i=2,2*n+1,2 do
                if redis.call('HGET',KEYS[1],ARGV[i]) ~= ARGV[i+1] then return 0 end
            end
            for i=2*n+2,#ARGV,2 do
                redis.call('HSET',KEYS[1],ARGV[i],ARGV[i+1])
            end
            return 1
            """, Long.class);

    private final JdbcTemplate db;
    private final StringRedisTemplate redis;
    private final long id;
    private final boolean apply;

    public OfferingReconciler(JdbcTemplate db, StringRedisTemplate redis,
            @Value("${campus.reconcile.offering-id}") long id,
            @Value("${campus.reconcile.apply:false}") boolean apply) {
        this.db = db;
        this.redis = redis;
        this.id = id;
        this.apply = apply;
    }

    @Scheduled(fixedDelayString = "${campus.reconcile.interval-ms:60000}")
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public void check() {
        // InnoDB next-key lock on the empty PENDING range prevents new admissions
        // until the Redis compare-and-set finishes. Never wait for a live saga here.
        if (!db.queryForList("""
                SELECT id FROM enrollment_request FORCE INDEX (idx_dispatch_offering)
                WHERE offering_id=? AND status='PENDING' LIMIT 1 FOR UPDATE
                """, Long.class, id).isEmpty()) {
            LOG.info("Reconcile {} skipped pending", id);
            return;
        }
        var offering = db.queryForMap("""
                SELECT course_id,semester_id,capacity,selected_count,version
                FROM campus_course.course_offering WHERE id=? FOR UPDATE
                """, id);
        long course = Long.parseLong(offering.get("course_id").toString());
        int capacity = Integer.parseInt(offering.get("capacity").toString());
        var active = db.queryForList("""
                SELECT id,student_id,course_id,semester_id,source_request_id FROM enrollment
                WHERE offering_id=? AND status='ENROLLED' FOR UPDATE
                """, id);
        var reserved = new HashSet<>(db.queryForList("""
                SELECT request_id FROM campus_course.course_capacity_reservation
                WHERE offering_id=? AND status='RESERVED' FOR UPDATE
                """, String.class, id));
        Map<String, String> expected = new HashMap<>();
        for (var row : active) {
            String source = (String) row.get("source_request_id");
            if (!offering.get("course_id").equals(row.get("course_id"))
                    || !offering.get("semester_id").equals(row.get("semester_id"))
                    || (source != null && !reserved.remove(source))
                    || expected.put("student:" + row.get("student_id"),
                            source == null ? "legacy-" + row.get("id") : source) != null) {
                LOG.warn("Reconcile {} inconsistent enrollment", id);
                return;
            }
        }
        if (!reserved.isEmpty() || active.size() > capacity) {
            LOG.warn("Reconcile {} ambiguous capacity ledger", id);
            return;
        }
        String key = RedisReservationService.key(course, id);
        Map<String,String> before = redis.<String,String>opsForHash().entries(key);
        Set<String> metadata = Set.of("remaining", "capacity", "offering_version");
        for (var entry : before.entrySet()) {
            if (!metadata.contains(entry.getKey()) && !entry.getValue().equals(expected.get(entry.getKey()))) {
                LOG.warn("Reconcile {} unknown reservation retained", id);
                return;
            }
        }
        if (Integer.parseInt(offering.get("selected_count").toString()) != active.size()) {
            LOG.warn("Reconcile {} count drift expected={} apply={}", id, active.size(), apply);
            if (apply) {
                db.update("""
                        UPDATE campus_course.course_offering SET selected_count=?,version=version+1 WHERE id=?
                        """, active.size(), id);
            }
            return; // Re-read the committed version on the next pass.
        }
        expected.put("capacity", Integer.toString(capacity));
        expected.put("remaining", Integer.toString(capacity - active.size()));
        expected.put("offering_version", offering.get("version").toString());
        if (!before.equals(expected)) {
            LOG.warn("Reconcile {} Redis drift apply={}", id, apply);
            if (apply) {
                List<String> args = new ArrayList<>();
                args.add(Integer.toString(before.size()));
                for (var map : List.of(before, expected)) {
                    map.forEach((field, value) -> { args.add(field); args.add(value); });
                }
                if (!Long.valueOf(1).equals(redis.execute(UPDATE, List.of(key), args.toArray()))) {
                    LOG.warn("Reconcile {} concurrent change retained", id);
                }
            }
        }
    }
}
