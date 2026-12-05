package ro.snapquest.contest.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.UUID;

@Entity
@Table(name = "user_profiles", uniqueConstraints = @UniqueConstraint(
        name = "uk_user_profiles_keycloak_subject", columnNames = "keycloak_subject"))
public class UserProfile {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "keycloak_subject", nullable = false, updatable = false, columnDefinition = "text")
    private String keycloakSubject;

    @Column(updatable = false, columnDefinition = "text")
    private String username;

    @Column(updatable = false, columnDefinition = "text")
    private String email;

    protected UserProfile() {
        // Required by JPA. Application code creates a profile from verified claims.
    }

    public UserProfile(String keycloakSubject, String username, String email) {
        this.keycloakSubject = keycloakSubject;
        this.username = username;
        this.email = email;
    }

    public UUID getId() { return id; }
    public String getKeycloakSubject() { return keycloakSubject; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
}
