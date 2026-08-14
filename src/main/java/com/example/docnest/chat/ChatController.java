package com.example.docnest.chat;

import com.example.docnest.common.web.TenantContext;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {
    private final GroundedChatService service;
    public ChatController(GroundedChatService service) { this.service=service; }
    @PostMapping public ChatResponse ask(@Valid @RequestBody ChatRequest request) {
        return service.ask(TenantContext.get(),request);
    }
}

