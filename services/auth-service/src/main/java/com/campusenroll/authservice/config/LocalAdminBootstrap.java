package com.campusenroll.authservice.config;

import com.campusenroll.authservice.service.AdminAccounts;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local-admin-bootstrap & !prod & !production")
public class LocalAdminBootstrap implements ApplicationRunner {

    private final AdminAccounts accounts;

    public LocalAdminBootstrap(AdminAccounts accounts) {
        this.accounts = accounts;
    }

    @Override
    public void run(ApplicationArguments args) {
        accounts.bootstrap(System.getenv("CAMPUS_ADMIN_USERNAME"), System.getenv("CAMPUS_ADMIN_PASSWORD"));
    }
}
