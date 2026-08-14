package com.example.docnest.chat;

import com.example.docnest.common.web.TenantContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * FR-7 conversation history endpoint at the path specified in the brief
 * (GET /api/v1/conversations/{id}).
 */
@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationController {

    private final GroundedChatService service;

    public ConversationController(GroundedChatService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public ConversationResponse conversation(@PathVariable String id) {
        return service.conversationOrThrow(TenantContext.get(), id);
    }
}
