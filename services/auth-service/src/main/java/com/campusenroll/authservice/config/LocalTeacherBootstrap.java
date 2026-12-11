package com.campusenroll.authservice.config;

import com.campusenroll.authservice.service.TeacherAccounts;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local-teacher-bootstrap & !prod & !production")
public class LocalTeacherBootstrap implements ApplicationRunner {

    private final TeacherAccounts accounts;

    public LocalTeacherBootstrap(TeacherAccounts accounts) {
        this.accounts = accounts;
    }

    @Override
    public void run(ApplicationArguments args) {
        accounts.bootstrap(System.getenv("CAMPUS_TEACHER_USERNAME"), System.getenv("CAMPUS_TEACHER_PASSWORD"),
                Long.parseLong(System.getenv("CAMPUS_TEACHER_ID")));
    }
}
