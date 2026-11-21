package com.foyeros.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * The site-wide security rules. The important default: every page requires sign-in unless it is
 * listed here as public. Spring Security also switches on, without any code here, protection against
 * forged form posts (CSRF), a fresh session id at sign-in (against session fixation), and
 * no-cache headers on pages for signed-in people.
 *
 * This class must not require the database, so the web-layer tests can load it on its own. The account
 * check that does need the database is added only when it is available.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectProvider<AccountStatusChecker> accountStatus)
            throws Exception {
        http
                .authorizeHttpRequests(requests -> requests
                        // The sign-in page itself, and the one stylesheet (the sign-in page needs it before anyone
                        // is signed in). The stylesheet is the same for everybody and holds no data.
                        .requestMatchers("/login", "/error", "/css/app.css").permitAll()
                        // Everything under /manager is for managers only. Anyone else gets a 403.
                        .requestMatchers("/manager/**").hasRole("MANAGER")
                        // Deliveries are handled by staff and managers (not handymen or residents).
                        .requestMatchers("/desk", "/history", "/deliveries/**").hasAnyRole("STAFF", "MANAGER")
                        // The names-only registry is for people who work in the building.
                        .requestMatchers("/registry/**").hasAnyRole("STAFF", "HANDYMAN", "MANAGER")
                        // Maintenance: workers see every request; residents see only their own unit's, under /my.
                        .requestMatchers("/maintenance/**").hasAnyRole("STAFF", "HANDYMAN", "MANAGER")
                        .requestMatchers("/my/**").hasRole("RESIDENT")
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/"))
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout"))
                .headers(headers -> headers
                        // The browser may only load scripts, styles and images from this site, and
                        // no other site may put this one in a frame (clickjacking).
                        .contentSecurityPolicy(csp -> csp
                                .policyDirectives("default-src 'self'; frame-ancestors 'none'; form-action 'self'"))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER)));

        // On every request, check the database still allows this person in (deactivated, password reset,
        // or still on a temporary password). Absent only in the database-free web-layer tests.
        accountStatus.ifAvailable(checker ->
                http.addFilterAfter(new AccountStatusFilter(checker), SecurityContextHolderFilter.class));
        return http.build();
    }

    /** Hashes passwords with bcrypt. The stored value is tagged "{bcrypt}" so the method can change later. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
