package com.foyeros.security;

import java.io.Serial;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.foyeros.user.AppUser;
import com.foyeros.user.Role;

/**
 * Who is signed in, in the form Spring Security understands. It is kept in the session, so it carries
 * only what pages need (id, building, name, role). Spring calls eraseCredentials() once the password
 * has been checked, which removes the stored hash from this object.
 */
public final class AppUserDetails implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final UUID buildingId;
    private final String buildingName;
    private final String buildingTimeZone;
    private final String name;
    private final String email;
    private final Role role;
    private final boolean enabled;
    private final Instant lockedUntil;
    private final Instant passwordChangedAt;
    private final UUID residentId;
    private String passwordHash;

    public AppUserDetails(AppUser user) {
        this.id = user.id();
        this.buildingId = user.buildingId();
        this.buildingName = user.buildingName();
        this.buildingTimeZone = user.buildingTimeZone();
        this.name = user.name();
        this.email = user.email();
        this.role = user.role();
        this.enabled = user.active();
        this.lockedUntil = user.lockedUntil() == null ? null : user.lockedUntil().toInstant();
        this.passwordChangedAt = user.passwordChangedAt() == null ? null : user.passwordChangedAt().toInstant();
        this.residentId = user.residentId();
        this.passwordHash = user.passwordHash();
    }

    /** For resident accounts, the registry record that decides which unit's requests this person may see; otherwise null. */
    public UUID getResidentId() {
        return residentId;
    }

    /**
     * When the password had last changed at the moment this person signed in. If the database later says
     * it changed again (a manager reset it, or it was changed elsewhere), this session is ended.
     */
    public Instant getPasswordChangedAt() {
        return passwordChangedAt;
    }

    public UUID getId() {
        return id;
    }

    /** Every query for building data must use this value, so one building never sees another's rows. */
    public UUID getBuildingId() {
        return buildingId;
    }

    public String getBuildingName() {
        return buildingName;
    }

    /** The building's time zone name (for example America/New_York), used to show times as people there expect. */
    public String getBuildingTimeZone() {
        return buildingTimeZone;
    }

    public String getName() {
        return name;
    }

    public Role getRole() {
        return role;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonLocked() {
        return lockedUntil == null || !lockedUntil.isAfter(Instant.now());
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public void eraseCredentials() {
        this.passwordHash = null;
    }
}
