package com.example.docnest.chat;

import com.example.docnest.common.ApiException;
import com.example.docnest.common.web.TenantContext;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {
 private final GroundedChatService service;
 public ChatController(GroundedChatService service){this.service=service;}
 @PostMapping public ChatResponse ask(@Valid @RequestBody ChatRequest request){return service.ask(TenantContext.get(),request);}
 @PostMapping(path="/stream",produces=MediaType.TEXT_EVENT_STREAM_VALUE)
 public SseEmitter stream(@Valid @RequestBody ChatRequest request){
  var tenant=TenantContext.get(); String correlationId=UUID.randomUUID().toString(); SseEmitter emitter=new SseEmitter(0L);
Thread.startVirtualThread(()->{try{service.stream(tenant,request,correlationId,event->{try{emitter.send(SseEmitter.event().name(name(event)).data(event));}catch(IOException|IllegalStateException e){throw new Disconnected();}});emitter.complete();}catch(Disconnected ignored){}catch(Exception e){try{emitter.send(SseEmitter.event().name("error").data(new ChatStreamEvent.Error(errorCode(e),"The chat stream could not be completed.",correlationId)));}catch(Exception ignored){}emitter.complete();}}); return emitter;
  }
  private static String errorCode(Exception e){
   if(e instanceof com.example.docnest.ai.ChatException||e instanceof com.example.docnest.ai.EmbeddingException)return "MODEL_PROVIDER_UNAVAILABLE";
   if(e instanceof ApiException.InvalidRequestException)return "INVALID_REQUEST";
   return "CHAT_STREAM_ERROR";
  }
  private static String name(ChatStreamEvent e){if(e instanceof ChatStreamEvent.Start)return "start";if(e instanceof ChatStreamEvent.Token)return "token";if(e instanceof ChatStreamEvent.Usage)return "usage";if(e instanceof ChatStreamEvent.Complete)return "complete";return "error";}
 @GetMapping("/conversations/{id}")
 public ConversationResponse conversation(@PathVariable String id) {
  var tenant = TenantContext.get();
  UUID conversationId;
  try {
   conversationId = UUID.fromString(id);
  } catch (IllegalArgumentException e) {
   throw new ApiException.InvalidRequestException("conversationId must be a UUID.");
  }
  var result = service.getConversation(tenant, conversationId);
  if (result == null) throw new ApiException.DocumentNotFoundException("Conversation not found.");
  return result;
 }
 private static final class Disconnected extends RuntimeException{}
}
