package com.campusenroll.courseservice.api;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.campusenroll.courseservice.support.CourseCapacityException;
import com.campusenroll.courseservice.support.RequestIds;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/staff")
public class TeachingController {
    private final JdbcTemplate db;
    public TeachingController(JdbcTemplate db) { this.db = db; }

    private static final String CLASSES = """
        SELECT o.id, c.name courseName, o.section_no sectionNo, t.name teacherName,
               s.name semesterName, o.capacity, o.selected_count selectedCount, o.status
        FROM course_offering o JOIN course c ON c.id=o.course_id
        JOIN teacher t ON t.id=o.teacher_id JOIN semester s ON s.id=o.semester_id
        """;

    @GetMapping("/teacher/offerings")
    public ApiResponse<?> mine(@AuthenticationPrincipal Jwt jwt, HttpServletRequest req) {
        return ApiResponse.success(db.queryForList(CLASSES + " WHERE o.teacher_id=? ORDER BY o.id",
                Long.parseLong(jwt.getSubject())), RequestIds.from(req));
    }

    @GetMapping("/admin/catalog")
    public ApiResponse<?> catalog(HttpServletRequest req) {
        return ApiResponse.success(Map.of(
                "courses", db.queryForList("SELECT id, code, name, credits, total_hours hours FROM course ORDER BY code"),
                "teachers", db.queryForList("SELECT id, name FROM teacher ORDER BY teacher_no"),
                "semesters", db.queryForList("SELECT id, name FROM semester ORDER BY starts_on DESC"),
                "offerings", db.queryForList(CLASSES + " ORDER BY o.id")), RequestIds.from(req));
    }

    public record Course(@NotBlank @Size(max=32) String code, @NotBlank @Size(max=160) String name,
                         @NotNull @Positive @Digits(integer=3,fraction=1) BigDecimal credits,
                         @Min(1) @Max(65535) int hours) {}
    @PostMapping("/admin/courses")
    public ApiResponse<?> create(@Valid @RequestBody Course c, HttpServletRequest req) {
        db.update("INSERT INTO course(code,name,credits,total_hours) VALUES (?,?,?,?)",
                c.code(),c.name(),c.credits(),c.hours());
        return ApiResponse.success(true,RequestIds.from(req));
    }
    @PutMapping("/admin/courses/{id}")
    public ApiResponse<?> edit(@PathVariable long id,@Valid @RequestBody Course c,HttpServletRequest req) {
        if (db.update("UPDATE course SET code=?,name=?,credits=?,total_hours=? WHERE id=?",
                c.code(),c.name(),c.credits(),c.hours(),id) != 1) throw conflict("课程不存在");
        return ApiResponse.success(true,RequestIds.from(req));
    }
    public record Section(@Positive long courseId,@Positive long teacherId,@Positive long semesterId,
                          @NotBlank @Size(max=32) String sectionNo,@Positive int capacity,
                          @Min(1) @Max(7) int day,@Min(1) @Max(255) int start,@Min(1) @Max(255) int end,
                          @Min(1) @Max(255) int firstWeek,@Min(1) @Max(255) int lastWeek,
                          @NotBlank @Size(max=128) String location) {}
    @PostMapping("/admin/offerings")
    @Transactional
    public ApiResponse<?> createSection(@Valid @RequestBody Section s,HttpServletRequest req) {
        if (s.end()<s.start() || s.lastWeek()<s.firstWeek()) throw conflict("结束节次或周次早于开始");
        if (db.queryForList("SELECT id FROM semester WHERE id=? FOR UPDATE",Long.class,s.semesterId()).isEmpty())
            throw conflict("学期不存在");
        checkOverlap(s.semesterId(), 0, s.teacherId(), s.location(),
                s.day(), s.start(), s.end(), s.firstWeek(), s.lastWeek());
        db.update("INSERT INTO course_offering(course_id,semester_id,teacher_id,section_no,capacity,status) VALUES (?,?,?,?,?,'PLANNED')",
                s.courseId(),s.semesterId(),s.teacherId(),s.sectionNo(),s.capacity());
        db.update("INSERT INTO course_schedule(offering_id,day_of_week,start_section,end_section,location,start_week,end_week) VALUES (LAST_INSERT_ID(),?,?,?,?,?,?)",
                s.day(),s.start(),s.end(),s.location(),s.firstWeek(),s.lastWeek());
        return ApiResponse.success(true,RequestIds.from(req));
    }
    public record Location(@Positive long id, @NotBlank @Size(max = 128) String location) {}

    public record SectionEdit(@Positive long teacherId, @Positive int capacity,
                              @NotNull List<@NotNull @Valid Location> schedules) {}

    private record EditableOffering(int selectedCount, long teacherId, String status) {}

    private record Slot(long id, String location, int day, int start, int end, int firstWeek, int lastWeek) {}

    @PutMapping("/admin/offerings/{id}")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ApiResponse<?> editSection(@PathVariable long id, @Valid @RequestBody SectionEdit edit,
                                      HttpServletRequest req) {
        // Use the same semester lock as creation, then lock the offering against seat mutations.
        long semesterId = db.queryForList("""
                SELECT s.id FROM semester s
                WHERE s.id = (SELECT semester_id FROM course_offering WHERE id = ?)
                FOR UPDATE
                """, Long.class, id).stream().findFirst().orElseThrow(() -> conflict("教学班不存在"));
        EditableOffering offering = db.query("""
                SELECT selected_count, teacher_id, status FROM course_offering WHERE id = ? FOR UPDATE
                """, (rs, row) -> new EditableOffering(rs.getInt("selected_count"), rs.getLong("teacher_id"),
                        rs.getString("status")), id).stream().findFirst().orElseThrow(() -> conflict("教学班不存在"));
        if (edit.capacity() < offering.selectedCount()) {
            throw conflict("容量不能低于已选人数");
        }
        if (db.queryForList("SELECT id FROM teacher WHERE id = ?", Long.class, edit.teacherId()).isEmpty()) {
            throw conflict("教师不存在");
        }

        List<Slot> slots = db.query("""
                SELECT id, location, day_of_week, start_section, end_section, start_week, end_week
                FROM course_schedule WHERE offering_id = ? ORDER BY id
                """, (rs, row) -> new Slot(rs.getLong("id"), rs.getString("location"), rs.getInt("day_of_week"),
                        rs.getInt("start_section"), rs.getInt("end_section"), rs.getInt("start_week"),
                        rs.getInt("end_week")), id);
        Map<Long, String> locations = new HashMap<>();
        for (Location location : edit.schedules()) {
            if (locations.putIfAbsent(location.id(), location.location().strip()) != null) {
                throw conflict("不能重复提交课时");
            }
        }
        if (locations.size() != slots.size() || slots.stream().anyMatch(slot -> !locations.containsKey(slot.id()))) {
            throw conflict("课时已变更，请刷新后重试");
        }
        for (Slot slot : slots) {
            String location = locations.get(slot.id());
            if (("PLANNED".equals(offering.status()) || "OPEN".equals(offering.status()))
                    && (offering.teacherId() != edit.teacherId() || !slot.location().equals(location))) {
                checkOverlap(semesterId, id, edit.teacherId(), location,
                        slot.day(), slot.start(), slot.end(), slot.firstWeek(), slot.lastWeek());
            }
            if (!slot.location().equals(location)) {
                db.update("UPDATE course_schedule SET location = ? WHERE id = ? AND offering_id = ?",
                        location, slot.id(), id);
            }
        }
        db.update("""
                UPDATE course_offering SET teacher_id = ?, capacity = ?, version = version + 1 WHERE id = ?
                """, edit.teacherId(), edit.capacity(), id);
        return ApiResponse.success(true, RequestIds.from(req));
    }

    private void checkOverlap(long semesterId, long excludedOfferingId, long teacherId, String location,
                              int day, int start, int end, int firstWeek, int lastWeek) {
        var overlaps = db.queryForList("""
                SELECT o.id FROM course_offering o JOIN course_schedule t ON t.offering_id=o.id
                WHERE o.semester_id=? AND o.id<>? AND o.status IN ('PLANNED','OPEN')
                AND (o.teacher_id=? OR t.location=?)
                AND t.day_of_week=? AND t.start_section<=? AND t.end_section>=?
                AND t.start_week<=? AND t.end_week>=? LIMIT 1
                """, semesterId, excludedOfferingId, teacherId, location, day, end, start, lastWeek, firstWeek);
        if (!overlaps.isEmpty()) throw conflict("教师或教室的上课时段冲突");
    }

    @PostMapping("/admin/offerings/{id}/open")
    public ApiResponse<?> open(@PathVariable long id,HttpServletRequest req) {
        if (db.update("""
                UPDATE course_offering o JOIN semester s ON o.semester_id=s.id JOIN course c ON o.course_id=c.id
                SET o.status='OPEN' WHERE o.id=? AND o.status='PLANNED' AND c.status='ACTIVE'
                AND s.status='ENROLLMENT_OPEN' AND CURRENT_TIMESTAMP BETWEEN s.enrollment_starts_at AND s.enrollment_ends_at
                """,id)!=1) throw conflict("仅开放选课期内的计划班级");
        return ApiResponse.success(true,RequestIds.from(req));
    }
    private static CourseCapacityException conflict(String message) { return new CourseCapacityException(40920,message); }
}
