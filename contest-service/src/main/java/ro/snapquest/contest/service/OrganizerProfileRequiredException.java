package ro.snapquest.contest.service;

public class OrganizerProfileRequiredException extends RuntimeException {
    public OrganizerProfileRequiredException() {
        super("Profilul organizatorului lipseste. Initializeaza-l prin PUT /api/v1/users/me.");
    }
}
