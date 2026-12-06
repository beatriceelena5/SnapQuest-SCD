package ro.snapquest.contest.unit.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.sql.SQLException;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import ro.snapquest.contest.entity.UserProfile;
import ro.snapquest.contest.exception.ProfileNotFoundException;
import ro.snapquest.contest.repository.UserProfileRepository;
import ro.snapquest.contest.service.UserProfileService;

/** Isolated service tests with mocked persistence and transaction dependencies. */
@Tag("unit")
class UserProfileServiceTest {
    private UserProfileRepository repository;
    private PlatformTransactionManager transactions;
    private UserProfileService service;

    @BeforeEach
    void setUp() {
        repository = mock(UserProfileRepository.class);
        transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        service = new UserProfileService(repository, transactions);
    }

    @Test
    void getMissingProfileDoesNotInsert() {
        when(repository.findByKeycloakSubject("subject")).thenReturn(Optional.empty());
        assertThrows(ProfileNotFoundException.class, () -> service.getExisting("subject"));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void putCreatesThroughJpaWhenMissing() {
        when(repository.findByKeycloakSubject("subject")).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        UserProfile result = service.initialize("subject", "initial-name", "initial@example.invalid");
        assertEquals("subject", result.getKeycloakSubject());
        assertEquals("initial-name", result.getUsername());
        assertEquals("initial@example.invalid", result.getEmail());
        verify(repository).saveAndFlush(result);
    }

    @Test
    void repeatedPutPreservesFirstMetadata() {
        UserProfile existing = new UserProfile("subject", "first", "first@example.invalid");
        when(repository.findByKeycloakSubject("subject")).thenReturn(Optional.of(existing));
        assertSame(existing, service.initialize("subject", "changed", "changed@example.invalid"));
        assertEquals("first", existing.getUsername());
        assertSame(existing, service.getExisting("subject"));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void conflictRollsBackBeforeReadingInANewTransaction() {
        UserProfile winner = new UserProfile("subject", "winner", null);
        SimpleTransactionStatus failed = new SimpleTransactionStatus();
        SimpleTransactionStatus retry = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenReturn(failed, retry);
        when(repository.findByKeycloakSubject("subject"))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(repository.saveAndFlush(any())).thenThrow(subjectConflict());
        assertSame(winner, service.initialize("subject", "loser", null));
        InOrder order = inOrder(transactions, repository);
        order.verify(transactions).getTransaction(any());
        order.verify(repository).findByKeycloakSubject("subject");
        order.verify(repository).saveAndFlush(any());
        order.verify(transactions).rollback(failed);
        order.verify(transactions).getTransaction(any());
        order.verify(repository).findByKeycloakSubject("subject");
        order.verify(transactions).commit(retry);
    }

    @Test
    void unrelatedIntegrityFailureIsNotHidden() {
        when(repository.findByKeycloakSubject("subject")).thenReturn(Optional.empty());
        DataIntegrityViolationException error = new DataIntegrityViolationException("unrelated constraint");
        when(repository.saveAndFlush(any())).thenThrow(error);
        assertSame(error, assertThrows(DataIntegrityViolationException.class,
                () -> service.initialize("subject", null, null)));
        verify(repository).findByKeycloakSubject("subject");
    }

    @Test
    void concurrentInitializationsBothReturnTheWinningProfile() throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        AtomicInteger lookups = new AtomicInteger();
        AtomicReference<UserProfile> persisted = new AtomicReference<>();
        when(repository.findByKeycloakSubject("subject")).thenAnswer(invocation -> {
            if (lookups.incrementAndGet() <= 2) {
                barrier.await(5, TimeUnit.SECONDS);
                return Optional.empty();
            }
            return Optional.ofNullable(persisted.get());
        });
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> {
            UserProfile candidate = invocation.getArgument(0);
            if (persisted.compareAndSet(null, candidate)) {
                return candidate;
            }
            throw subjectConflict();
        });
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<UserProfile> first = pool.submit(() -> service.initialize("subject", "first", null));
            Future<UserProfile> second = pool.submit(() -> service.initialize("subject", "second", null));
            UserProfile firstResult = first.get(10, TimeUnit.SECONDS);
            UserProfile secondResult = second.get(10, TimeUnit.SECONDS);
            assertSame(firstResult, secondResult);
            assertSame(persisted.get(), firstResult);
            verify(repository, times(2)).saveAndFlush(any());
        }
    }

    private DataIntegrityViolationException subjectConflict() {
        return new DataIntegrityViolationException("duplicate subject", new ConstraintViolationException(
                "duplicate subject", new SQLException("unique violation", "23505"),
                "uk_user_profiles_keycloak_subject"));
    }
}
