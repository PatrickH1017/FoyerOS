package com.foyeros.web;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Component;

/**
 * One-time tokens that stop a form being submitted twice. A form page asks for a token and puts it in a
 * hidden field; when the form comes back, the token is used up. A second submission with the same
 * token (a double-click, or the browser's Back and resubmit) finds it already used and is refused, so one
 * package can never become two deliveries.
 */
@Component
public class FormTokens {

    private static final String ATTRIBUTE = "formTokens";
    private static final int MAX_TOKENS = 20; // old unused tokens are forgotten, so the session cannot grow forever

    /** Creates a token, remembers it in the session, and returns it for the form's hidden field. */
    public String issue(HttpSession session) {
        Set<String> tokens = tokens(session);
        String token = UUID.randomUUID().toString();
        synchronized (tokens) {
            tokens.add(token);
            Iterator<String> oldest = tokens.iterator();
            while (tokens.size() > MAX_TOKENS && oldest.hasNext()) {
                oldest.next();
                oldest.remove();
            }
        }
        return token;
    }

    /** Uses the token up. True only the first time a token that this session issued is presented. */
    public boolean consume(HttpSession session, String token) {
        return token != null && tokens(session).remove(token);
    }

    @SuppressWarnings("unchecked")
    private Set<String> tokens(HttpSession session) {
        synchronized (session) {
            Set<String> tokens = (Set<String>) session.getAttribute(ATTRIBUTE);
            if (tokens == null) {
                tokens = Collections.synchronizedSet(new LinkedHashSet<>());
                session.setAttribute(ATTRIBUTE, tokens);
            }
            return tokens;
        }
    }
}
