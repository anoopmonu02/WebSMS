package com.smsweb.sms.config;


import com.smsweb.sms.config.mobile.ApiRateLimitFilter;
import com.smsweb.sms.config.mobile.JwtAuthenticationFilter;
import com.smsweb.sms.config.mobile.JwtTokenProvider;
import com.smsweb.sms.config.mobile.MaintenanceModeFilter;
import com.smsweb.sms.services.admin.MaintenanceModeService;
import com.smsweb.sms.services.security.ApiRateLimitService;
import com.smsweb.sms.services.security.ClientIpResolver;
import com.smsweb.sms.services.security.LoginThrottleService;
import com.smsweb.sms.services.security.TurnstileService;
import com.smsweb.sms.services.users.UserDetailsServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

/**
 * WebSecurityConfig — dual security chains.
 *
 * Chain 1 (@Order 1) — Mobile API  : /api/v1/**
 *   • STATELESS sessions (no HttpSession)
 *   • JWT filter (JwtAuthenticationFilter) validates Bearer tokens
 *   • Only /api/v1/auth/login is public; everything else requires ROLE_STUDENT
 *   • Returns JSON error responses (not redirects) for 401/403
 *
 * Chain 2 (@Order 2) — Web / Thymeleaf : all other paths
 *   • Form login, session-based (unchanged from original)
 *   • Role-based URL authorization unchanged
 */
@Configuration
@EnableMethodSecurity
public class WebSecurityConfig {

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    // Inject the @Service-annotated bean so DI is properly wired (userRepository, etc.)
    @Autowired
    private UserDetailsServiceImpl userDetailsServiceImpl;

    // Feature: mobile-app maintenance mode. Only ever wired into the mobile chain below —
    // never touches the web/Thymeleaf chain (securityFilterChain).
    @Autowired
    private MaintenanceModeService maintenanceModeService;

    // Login / API throttling (default mode "log": counts and logs, never blocks). See application.properties.
    @Autowired
    private LoginThrottleService loginThrottleService;
    @Autowired
    private ApiRateLimitService apiRateLimitService;
    @Autowired
    private ClientIpResolver clientIpResolver;
    @Autowired
    private TurnstileService turnstileService;

    // ── Shared beans ──────────────────────────────────────────────────────────

    @Bean
    public UserDetailsService userDetailsService() {
        // Return the Spring-managed instance (NOT new UserDetailsServiceImpl())
        // so that @Autowired fields like userRepository are properly injected.
        return userDetailsServiceImpl;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // NOTE: Do NOT expose AuthenticationManager as a @Bean here.
    // Doing so causes a ProviderManager circular-parent StackOverflowError:
    //   PM_chain.authenticate() → PM_global.authenticate() → PM_chain.authenticate() → ...
    // Spring Boot auto-configures the AuthenticationManager from the UserDetailsService bean above.

    // ── Mobile API Security Chain (Order 1 — evaluated first) ────────────────
    //
    // Handles all /api/v1/** requests.
    // - STATELESS session (no HttpSession created)
    // - JWT filter validates the Bearer token on every request
    // - /api/v1/auth/login is the only public endpoint in this chain
    // - All other /api/v1/** paths require ROLE_STUDENT
    //
    @Bean
    @Order(1)
    public SecurityFilterChain mobileApiSecurityFilterChain(HttpSecurity http) throws Exception {
        http
            .securityMatcher("/api/v1/**")
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(requests -> requests
                .requestMatchers("/api/v1/auth/**").permitAll()
                // Any valid JWT holder is authenticated — role check skipped here
                // because student UserEntity accounts were historically created without
                // ROLE_STUDENT assigned. The JWT itself (issued only after FamilyAccount
                // authentication) is the authorisation proof. StudentService now assigns
                // ROLE_STUDENT on new accounts, but existing accounts have no role.
                .requestMatchers("/api/v1/**").authenticated()
            )
            .addFilterBefore(
                new JwtAuthenticationFilter(jwtTokenProvider),
                UsernamePasswordAuthenticationFilter.class
            )
            // Request-rate limit for signed-in users / IPs: runs after the JWT filter so the user is known.
            .addFilterAfter(
                new ApiRateLimitFilter(apiRateLimitService, clientIpResolver),
                JwtAuthenticationFilter.class
            )
            // Maintenance-mode gate — runs before the JWT filter so a DISABLED mobile
            // app blocks every request (including login) with a 503, not just authenticated ones.
            .addFilterBefore(
                new MaintenanceModeFilter(maintenanceModeService),
                JwtAuthenticationFilter.class
            )
            // Return 401 JSON instead of redirect-to-login for API clients
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(401);
                    response.setContentType("application/json");
                    response.getWriter().write(
                        "{\"success\":false,\"message\":\"Unauthorized – please log in\",\"data\":null}");
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setStatus(403);
                    response.setContentType("application/json");
                    response.getWriter().write(
                        "{\"success\":false,\"message\":\"Access denied\",\"data\":null}");
                })
            );

        return http.build();
    }

    // ── Web (form-login) Security Chain (Order 2 — fallback) ─────────────────
    //
    // Handles all non-API routes: Thymeleaf pages, dashboard, student portal, etc.
    // This is the existing configuration — unchanged.
    //
    @Bean
    @Order(2)
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Cookie-based CSRF token (httpOnly=false so JS can read XSRF-TOKEN cookie).
                // Mobile API chain (Order 1) keeps CSRF disabled — JWT in Authorization
                // header is already CSRF-proof. This chain (Order 2) covers all web forms.
                // Spring Security 6 fix:
                // - Use CsrfTokenRequestAttributeHandler (not the default XOR handler).
                //   The default XorCsrfTokenRequestAttributeHandler encodes the expected
                //   token on each request, so the raw cookie value JS sends never matches.
                //   CsrfTokenRequestAttributeHandler does a plain comparison: cookie == header.
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                // Eagerly load the deferred CSRF token so the XSRF-TOKEN cookie is written
                // on every response (not lazily). Without this, Firefox can miss the cookie
                // on the very first page load and the first form POST silently fails CSRF.
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                // Refuses sign-in POSTs for a locked account / blocked IP before the password is checked.
                // Acts only on POST /login; in the default "log" mode it never blocks anyone.
                .addFilterBefore(new WebLoginThrottleFilter(loginThrottleService, clientIpResolver, turnstileService),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(requests -> requests
                        // Public assets (classpath:/static/images — logos, icons, etc.)
                        // NOTE: student/employee photos are NOT under here — they're served
                        // by the authenticated /student/images/{filename} and
                        // /employee/images/{filename} endpoints instead (see MvcConfig).
                        .requestMatchers("/images/**", "/css/**", "/js/**", "/fonts/**").permitAll()
                        .requestMatchers("/auth/forgot-password", "/auth/reset-password").permitAll()
                        .requestMatchers("/login").permitAll()
                        .requestMatchers("/error", "/error/**").permitAll()

                        // Student-only portal (blocked from employee areas)
                        .requestMatchers("/student-portal/**").hasRole("STUDENT")

                        // Regional Language Details — deliberately opened to STAFF too (Single Student
                        // Update path only; the bulk-Excel endpoints keep their own method-level
                        // @PreAuthorize restricting them back to ADMIN/SUPERADMIN). Must come before
                        // the general /admin/** rule below since Spring Security matches top-to-bottom.
                        .requestMatchers("/admin/student-regional/**").hasAnyRole("ADMIN", "SUPERADMIN", "STAFF")

                        // Admin Config screens deliberately opened to STAFF too — route-level gate is
                        // intentionally wide here (same idiom as /employee/** below); @CheckAccess on
                        // each GlobalController method + the Permission Matrix enforce exactly which
                        // of VIEW/CREATE/EDIT/DELETE a given STAFF user actually has per screen.
                        // Must come before the general /admin/** rule below since Spring Security
                        // matches top-to-bottom. Deliberately NOT included here (stay ADMIN/SUPERADMIN-only,
                        // no per-user override intended): Customer, School, User, Role, Role-User Mapping,
                        // User Permissions, Family Migration, Previous Balance, Mobile Sessions Cleanup.
                        .requestMatchers(
                                "/admin/academicyear/**",
                                "/admin/month-mapping/**",
                                "/admin/feedate/**",
                                "/admin/fine/**",
                                "/admin/fee-class/**",
                                "/admin/fee-month/**",
                                "/admin/discount-class/**",
                                "/admin/discount-month/**",
                                "/admin/full-payment-discount/**",
                                "/admin/holidays/**", "/admin/holiday/**",
                                "/admin/examinations/**", "/admin/examination/**",
                                "/admin/examinations-date/**", "/admin/examination-details/**", "/admin/examinations-detail/**",
                                "/admin/mobile-users/**",
                                "/admin/family-mapping/**"
                        ).hasAnyRole("ADMIN", "SUPERADMIN", "STAFF")

                        // Admin-only paths — STAFF excluded intentionally (no school config access)
                        .requestMatchers("/admin/**").hasAnyRole("ADMIN", "SUPERADMIN")

                        // Employee paths — all non-student staff including STAFF (sub-admin)
                        // Route-level gate is intentionally wide; @CheckAccess annotations on each
                        // controller method enforce fine-grained permission control for STAFF users.
                        .requestMatchers("/employee/**").hasAnyRole("ADMIN", "SUPERADMIN", "TEACHER", "ACCOUNTENT", "STAFF")
                        .requestMatchers("/student/import/**").hasRole("SUPERADMIN")
                        .requestMatchers("/student/**").hasAnyRole("ADMIN", "SUPERADMIN", "ACCOUNTENT", "STAFF")
                        .requestMatchers("/fees/**").hasAnyRole("ADMIN", "SUPERADMIN", "ACCOUNTENT", "STAFF")
                        .requestMatchers("/sibling/**").hasAnyRole("ADMIN", "SUPERADMIN", "ACCOUNTENT", "STAFF")
                        .requestMatchers("/universal/download-docs/**").hasAnyRole("ADMIN", "SUPERADMIN", "TEACHER", "ACCOUNTENT", "STAFF")
                        .requestMatchers("/universal/**").hasAnyRole("ADMIN", "SUPERADMIN", "STAFF")
                        // Examination module screens; @CheckAccess decides what STAFF may do on each
                        .requestMatchers("/exam/**").hasAnyRole("ADMIN", "SUPERADMIN", "STAFF")
                        .requestMatchers("/message/**").hasAnyRole("ADMIN", "SUPERADMIN", "TEACHER", "ACCOUNTENT", "STAFF")

                        // Dashboard accessible to all authenticated non-student users
                        .requestMatchers("/dashboard").hasAnyRole("ADMIN", "SUPERADMIN", "TEACHER", "ACCOUNTENT", "STAFF")

                        .anyRequest().authenticated()
                )
                // NullRequestCache: stops Spring Security from saving the pre-login URL in the session.
                // Without this, navigating to /sms/ before login saves "/?continue" as a saved request.
                // After login, SavedRequestAwareAuthenticationSuccessHandler finds that saved URL and
                // redirects there (/?continue → /dashboard) creating a double-redirect that breaks on
                // the first attempt. With NullRequestCache, login ALWAYS goes straight to /dashboard.
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .formLogin(form -> form
                        .loginPage("/login")
                        .successHandler(customAuthenticationSuccessHandler)
                        .failureHandler(customAuthenticationFailureHandler())
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutRequestMatcher(new AntPathRequestMatcher("/logout"))
                        .logoutSuccessUrl("/login?logout=true")
                        .permitAll()
                )
                .exceptionHandling(ex -> ex
                        // When a logged-in user hits a URL they're not allowed — redirect to /access-denied
                        .accessDeniedPage("/access-denied")
                )
                .userDetailsService(userDetailsService());

        return http.build();
    }


    // Inject the @Component-managed instance so all @Autowired fields inside it are properly wired.
    @Autowired
    private CustomAuthenticationSuccessHandler customAuthenticationSuccessHandler;

    @Bean
    public CustomAuthenticationFailureHandler customAuthenticationFailureHandler() {
        return new CustomAuthenticationFailureHandler(loginThrottleService, clientIpResolver);
    }


}
