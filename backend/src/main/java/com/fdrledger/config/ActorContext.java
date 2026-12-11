package com.fdrledger.config;

import com.fdrledger.domain.model.Role;

public record ActorContext(Role role, String actorId) {
    public static final String REQUEST_ATTR = "com.fdrledger.config.ActorContext";
}
