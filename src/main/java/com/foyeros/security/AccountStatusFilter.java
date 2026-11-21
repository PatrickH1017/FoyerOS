package com.foyeros.security;

import java.io.IOException;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Runs on every request after Spring has worked out who is signed in. It asks AccountStatusChecker whether
 * that person's account still allows it:
 * - if not, their session is ended and they are sent to the sign-in page;
 * - if they still have a temporary password, they can only reach the change-password page and sign out.
 *
 * This is deliberately not a Spring bean, because Spring would also register any filter bean in the
 * server's own chain. SecurityConfig builds it and adds it to the security chain only.
 */
public class AccountStatusFilter extends OncePerRequestFilter {

    /** What a person with a temporary password may still open. */
    private static final Set<String> ALLOWED_WHILE_CHANGING = Set.of("/password", "/logout", "/login", "/error");

    /**
     * The one public stylesheet. It is skipped on purpose, for two reasons: a person who still has a temporary
     * password would otherwise be redirected away from it and see the change-password page unstyled, and the
     * page would cost a database check on every page load for a file that is the same for everyone. Only this
     * exact path is skipped, never a whole folder, so nothing else can slip past the account check.
     */
    private static final String STYLESHEET = "/css/app.css";

    private final AccountStatusChecker checker;

    public AccountStatusFilter(AccountStatusChecker checker) {
        this.checker = checker;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return STYLESHEET.equals(request.getRequestURI().substring(request.getContextPath().length()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AppUserDetails signedIn) {
            switch (checker.check(signedIn)) {
                case SIGN_OUT -> {
                    SecurityContextHolder.clearContext();
                    HttpSession session = request.getSession(false);
                    if (session != null) {
                        session.invalidate();
                    }
                    response.sendRedirect(request.getContextPath() + "/login");
                    return;
                }
                case CHANGE_PASSWORD -> {
                    String path = request.getRequestURI().substring(request.getContextPath().length());
                    if (!ALLOWED_WHILE_CHANGING.contains(path)) {
                        response.sendRedirect(request.getContextPath() + "/password");
                        return;
                    }
                }
                case OK -> {
                    // nothing to do
                }
            }
        }
        chain.doFilter(request, response);
    }
}
