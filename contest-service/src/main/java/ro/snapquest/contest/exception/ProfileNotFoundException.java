package ro.snapquest.contest.exception;

public class ProfileNotFoundException extends RuntimeException {
    public ProfileNotFoundException() {
        super("Profile not initialized. Call PUT /api/v1/users/me first.");
    }
}
