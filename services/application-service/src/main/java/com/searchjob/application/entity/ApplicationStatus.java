package com.searchjob.application.entity;

/** Lower-case names deliberately match the shared event schema and REST contract. */
public enum ApplicationStatus {
    submitted, reviewing, shortlisted, interview_scheduled, offered, rejected, withdrawn, hired;

    public boolean canTransitionTo(ApplicationStatus next) {
        return switch (this) {
            case submitted -> next == reviewing || next == rejected;
            case reviewing -> next == shortlisted || next == rejected;
            case shortlisted -> next == interview_scheduled || next == rejected;
            case interview_scheduled -> next == offered || next == rejected;
            case offered -> next == hired || next == rejected;
            default -> false;
        };
    }
    public boolean canWithdraw() { return this != rejected && this != hired && this != withdrawn; }
}
