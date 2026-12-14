package com.adscale.service;

import com.adscale.entity.AuditLog;
import com.adscale.mapper.AuditLogMapper;
import com.adscale.security.SecurityUtils;
import com.adscale.security.UserDetailsServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 审计留痕：账号操作（actor_type=1）与邀请码填写者（actor_type=2）。
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogMapper auditLogMapper;
    private final UserDetailsServiceImpl userDetailsService;
    private final ObjectMapper objectMapper;

    public void recordAccount(String tableName, String rowId, String action, Object oldValue, Object newValue) {
        record(tableName, rowId, action, 1, userId(), null, oldValue, newValue);
    }

    public void recordInvite(String tableName, String rowId, String action, String inviteCodeId, Object newValue) {
        record(tableName, rowId, action, 2, null, inviteCodeId, null, newValue);
    }

    private void record(String tableName, String rowId, String action, int actorType,
                        String operatorId, String actorRef, Object oldValue, Object newValue) {
        AuditLog log = new AuditLog();
        log.setTableName(tableName);
        log.setRowId(rowId);
        log.setAction(action);
        log.setActorType(actorType);
        log.setOperatorId(operatorId);
        log.setActorRef(actorRef);
        log.setOldValue(toJson(oldValue));
        log.setNewValue(toJson(newValue));
        log.setCreatedAt(LocalDateTime.now());
        auditLogMapper.insert(log);
    }

    private String userId() {
        return userDetailsService.userIdOf(SecurityUtils.currentUsername());
    }

    @SneakyThrows
    private String toJson(Object o) {
        return o == null ? null : objectMapper.writeValueAsString(o);
    }
}
