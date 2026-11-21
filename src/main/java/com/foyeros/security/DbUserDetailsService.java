package com.foyeros.security;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.foyeros.user.UserRepository;

/**
 * Tells Spring Security how to find a person by what they typed in the sign-in form (their email).
 * Spring then compares the typed password with the stored hash itself. It also reports the same
 * "bad credentials" failure for an unknown email as for a wrong password, so the form cannot be
 * used to discover which emails have accounts.
 */
@Service
public class DbUserDetailsService implements UserDetailsService {

    private final UserRepository users;

    public DbUserDetailsService(UserRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        return users.findByEmail(email.trim())
                .map(AppUserDetails::new)
                .orElseThrow(() -> new UsernameNotFoundException("No account for that email"));
    }
}
