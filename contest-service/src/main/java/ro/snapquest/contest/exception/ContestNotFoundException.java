package ro.snapquest.contest.exception;

public class ContestNotFoundException extends RuntimeException {
    public ContestNotFoundException() { super("Contest not found."); }
}
