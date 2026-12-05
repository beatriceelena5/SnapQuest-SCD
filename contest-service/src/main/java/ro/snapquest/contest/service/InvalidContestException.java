package ro.snapquest.contest.service;

public class InvalidContestException extends RuntimeException {
    public InvalidContestException(String detail) { super(detail); }
}
