package iuh.fit.identityservice.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;

public class AdminAuthenticationToken extends AbstractAuthenticationToken {

    private final transient AdminActor actor;

    public AdminAuthenticationToken(AdminActor actor, Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.actor = actor;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public AdminActor getPrincipal() {
        return actor;
    }

    @Override
    public String getName() {
        return actor.userId();
    }
}
