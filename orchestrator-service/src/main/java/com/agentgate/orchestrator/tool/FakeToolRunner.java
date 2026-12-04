package com.agentgate.orchestrator.tool;

import com.agentgate.orchestrator.entity.Action;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class FakeToolRunner implements ToolRunner {

    private final double failureRate;

    public FakeToolRunner(@Value("${agentgate.tool.failure-rate:0.0}") double failureRate) {
        this.failureRate = failureRate;
    }

    @Override
    public ToolResult run(Action action) {
        String mode = readMode(action.getInput());
        long estimate = action.getEstimatedCost();

        if ("HTTP_500".equalsIgnoreCase(mode)) {
            throw new ToolFailedException("Simulated HTTP 500 from tool");
        }
        if ("SLOW_3S".equalsIgnoreCase(mode)) {
            sleep(3000);
            return new ToolResult(estimate);
        }
        if ("VARIABLE_COST".equalsIgnoreCase(mode)) {
            sleep(200);
            long min = Math.max(1L, estimate / 2);
            long cost = ThreadLocalRandom.current().nextLong(min, estimate + 1);
            return new ToolResult(cost);
        }

        if (failureRate > 0.0 && ThreadLocalRandom.current().nextDouble() < failureRate) {
            throw new ToolFailedException("Simulated random tool failure (rate=" + failureRate + ")");
        }

        sleep(200);
        return new ToolResult(estimate);
    }

    private String readMode(Map<String, Object> input) {
        if (input == null || !input.containsKey("simulate") || input.get("simulate") == null) {
            return "NORMAL";
        }
        return String.valueOf(input.get("simulate"));
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ToolFailedException("Tool interrupted");
        }
    }
}