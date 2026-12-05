package ro.snapquest.contest.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "contests")
public class Contest {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organizer_id", nullable = false, updatable = false)
    private UserProfile organizer;

    @Column(nullable = false, length = 200)
    private String title;
    @Column(nullable = false, columnDefinition = "text")
    private String description;
    @Column(nullable = false, columnDefinition = "timestamp with time zone")
    private Instant registrationStartsAt;
    @Column(nullable = false, columnDefinition = "timestamp with time zone")
    private Instant registrationEndsAt;
    @Column(nullable = false, columnDefinition = "timestamp with time zone")
    private Instant judgingStartsAt;
    @Column(nullable = false, columnDefinition = "timestamp with time zone")
    private Instant judgingEndsAt;
    @Column(nullable = false)
    private Integer publicVoteLimit;
    @Column(nullable = false)
    private Boolean allowParticipantVoting;

    protected Contest() { /* JPA */ }

    public Contest(UserProfile organizer, String title, String description, Instant registrationStartsAt,
                   Instant registrationEndsAt, Instant judgingStartsAt, Instant judgingEndsAt,
                   Integer publicVoteLimit, Boolean allowParticipantVoting) {
        this.organizer = organizer;
        this.title = title;
        this.description = description;
        this.registrationStartsAt = registrationStartsAt;
        this.registrationEndsAt = registrationEndsAt;
        this.judgingStartsAt = judgingStartsAt;
        this.judgingEndsAt = judgingEndsAt;
        this.publicVoteLimit = publicVoteLimit;
        this.allowParticipantVoting = allowParticipantVoting;
    }

    public UUID getId() { return id; }
    public UserProfile getOrganizer() { return organizer; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public Instant getRegistrationStartsAt() { return registrationStartsAt; }
    public Instant getRegistrationEndsAt() { return registrationEndsAt; }
    public Instant getJudgingStartsAt() { return judgingStartsAt; }
    public Instant getJudgingEndsAt() { return judgingEndsAt; }
    public Integer getPublicVoteLimit() { return publicVoteLimit; }
    public Boolean getAllowParticipantVoting() { return allowParticipantVoting; }
}
