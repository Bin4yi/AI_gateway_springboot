package com.agentgate.orchestrator.tool;

import com.agentgate.orchestrator.entity.Action;

public interface ToolRunner {

    ToolResult run(Action action);
}