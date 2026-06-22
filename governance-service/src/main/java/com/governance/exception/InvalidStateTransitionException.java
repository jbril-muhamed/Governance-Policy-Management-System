package com.governance.exception;

import com.governance.model.PolicyStatus;

public class InvalidStateTransitionException extends RuntimeException {

    public InvalidStateTransitionException(PolicyStatus current, PolicyStatus target) {
        super("Invalid state transition from " + current + " to " + target);
    }
}
