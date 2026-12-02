package com.agentgate.orchestrator.tool;

public class ToolFailedException extends RuntimeException {

    public ToolFailedException(String message) {
        super(message);
    }
}