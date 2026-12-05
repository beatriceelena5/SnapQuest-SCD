package ro.snapquest.contest.service;

public class ContestNotFoundException extends RuntimeException {
    public ContestNotFoundException() { super("Concursul nu exista."); }
}
