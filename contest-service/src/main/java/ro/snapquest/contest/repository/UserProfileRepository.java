package ro.snapquest.contest.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;
import ro.snapquest.contest.entity.UserProfile;

public interface UserProfileRepository extends JpaRepository<UserProfile, UUID> {
    @Transactional(readOnly = true)
    Optional<UserProfile> findByKeycloakSubject(String keycloakSubject);
}
