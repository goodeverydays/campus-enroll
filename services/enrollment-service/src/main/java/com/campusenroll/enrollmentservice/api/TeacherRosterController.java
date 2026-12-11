package com.campusenroll.enrollmentservice.api;

import java.util.ArrayList;
import java.util.Map;
import com.campusenroll.enrollmentservice.config.InternalClientProperties;
import com.campusenroll.enrollmentservice.support.RequestIds;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

@RestController
public class TeacherRosterController {
    private final RestClient courses;
    private final RestClient students;
    private final JdbcTemplate db;
    public TeacherRosterController(InternalClientProperties clients, JdbcTemplate db) {
        this.db = db;
        courses = RestClient.create(clients.courseBaseUrl());
        students = RestClient.create(clients.studentBaseUrl());
    }
    @GetMapping("/api/v1/staff/teacher/offerings/{id}/roster")
    public ResponseEntity<?> roster(@PathVariable long id,@AuthenticationPrincipal Jwt jwt,HttpServletRequest req) {
        String trace = RequestIds.from(req);
        var offering = courses.get().uri("/api/v1/course-offerings/{id}",id).retrieve().body(JsonNode.class);
        if (offering == null || !jwt.getSubject().equals(offering.at("/data/offering/teacherId").asText()))
            return ResponseEntity.status(403).body(ApiResponse.error(40300,"无权查看此班名单",trace));
        var roster = new ArrayList<Map<String,String>>();
        for (long student : db.queryForList("SELECT student_id FROM enrollment WHERE offering_id=? AND status='ENROLLED' ORDER BY student_id",Long.class,id)) {
            var profile = students.get().uri("/internal/v1/students/{id}",student).retrieve().body(JsonNode.class);
            var row = profile.path("data");
            roster.add(Map.of("studentNo",row.path("studentNo").asText(),"name",row.path("name").asText()));
        }
        return ResponseEntity.ok(ApiResponse.success(roster,trace));
    }
}
