package com.agentgate.budget.config;

import com.agentgate.budget.service.BudgetRebuildService;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class StartupConfig {

    @Bean
    public ApplicationRunner rebuildBudgetsOnStartup(BudgetRebuildService rebuildService) {
        return args -> rebuildService.rebuildAll();
    }
}