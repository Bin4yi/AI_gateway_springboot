package com.agentgate.orchestrator.exception;

import java.util.UUID;

public class ActionNotFoundException extends RuntimeException {

    public ActionNotFoundException(UUID id) {
        super("Action not found: " + id);
    }
}