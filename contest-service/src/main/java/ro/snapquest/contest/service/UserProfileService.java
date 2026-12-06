package ro.snapquest.contest.service;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import ro.snapquest.contest.entity.UserProfile;
import ro.snapquest.contest.exception.ProfileNotFoundException;
import ro.snapquest.contest.repository.UserProfileRepository;

@Service
public class UserProfileService {
    private static final String SUBJECT_CONSTRAINT = "uk_user_profiles_keycloak_subject";
    private final UserProfileRepository repository;
    private final TransactionTemplate writes;
    private final TransactionTemplate reads;

    public UserProfileService(UserProfileRepository repository, PlatformTransactionManager transactions) {
        this.repository = repository;
        this.writes = new TransactionTemplate(transactions);
        this.writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.reads = new TransactionTemplate(transactions);
        this.reads.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.reads.setReadOnly(true);
    }

    public UserProfile getExisting(String subject) {
        return reads.execute(status -> repository.findByKeycloakSubject(subject)
                .orElseThrow(ProfileNotFoundException::new));
    }

    public UserProfile initialize(String subject, String username, String email) {
        try {
            return writes.execute(status -> repository.findByKeycloakSubject(subject)
                    .orElseGet(() -> repository.saveAndFlush(new UserProfile(subject, username, email))));
        } catch (DataIntegrityViolationException conflict) {
            if (!isSubjectConflict(conflict)) {
                throw conflict;
            }
            // execute() has already rolled back the failed insert transaction.
            // PostgreSQL releases the unique-index conflict after the winner commits.
            return getExisting(subject);
        }
    }

    private boolean isSubjectConflict(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState())
                    && SUBJECT_CONSTRAINT.equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
