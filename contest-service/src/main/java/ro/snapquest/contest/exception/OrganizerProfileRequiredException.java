package ro.snapquest.contest.exception;

public class OrganizerProfileRequiredException extends RuntimeException {
    public OrganizerProfileRequiredException() {
        super("Organizer profile not initialized. Call PUT /api/v1/users/me first.");
    }
}
