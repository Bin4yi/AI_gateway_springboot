package com.agentgate.orchestrator.controller;

import com.agentgate.orchestrator.dto.AuditVerifyResponse;
import com.agentgate.orchestrator.service.AuditService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping("/verify")
    public AuditVerifyResponse verify(@RequestParam("tenantId") String tenantId) {
        return auditService.verify(tenantId);
    }
}