package com.campusenroll.enrollmentservice.client;

import java.util.List;

public record EnrollmentCandidate(
        long courseId,
        long offeringId,
        long semesterId,
        int remainingCount,
        int capacity,
        long offeringVersion,
        List<CourseSchedule> schedules) {

    public EnrollmentCandidate {
        schedules = List.copyOf(schedules);
    }
}
