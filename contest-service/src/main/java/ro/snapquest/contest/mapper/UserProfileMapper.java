package ro.snapquest.contest.mapper;

import java.util.Collection;
import java.util.LinkedHashSet;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;
import ro.snapquest.contest.config.KeycloakRoleConverter;
import ro.snapquest.contest.entity.UserProfile;
import ro.snapquest.contest.generated.dto.UserProfileResponse;
import ro.snapquest.contest.generated.dto.UserRole;

@Component
public class UserProfileMapper {
    public UserProfileResponse toResponse(UserProfile profile, Collection<? extends GrantedAuthority> authorities) {
        LinkedHashSet<UserRole> roles = new LinkedHashSet<>();
        authorities.stream().map(GrantedAuthority::getAuthority).filter(value -> value.startsWith("ROLE_"))
                .map(value -> value.substring(5)).filter(KeycloakRoleConverter.ROLES::contains)
                .sorted().map(UserRole::fromValue).forEach(roles::add);
        return new UserProfileResponse().id(profile.getId()).keycloakSubject(profile.getKeycloakSubject())
                .username(profile.getUsername()).email(profile.getEmail()).roles(roles);
    }
}
