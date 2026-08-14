package com.example.docnest.chat;

import com.example.docnest.ai.ChatException;
import com.example.docnest.common.config.AppProperties;
import org.springframework.stereotype.Component;

@Component
public final class ConfiguredChatGateway implements ChatGateway {
    private final AppProperties properties;
    public ConfiguredChatGateway(AppProperties properties) { this.properties = properties; }
    @Override public String complete(String prompt) {
        if (!"deterministic".equalsIgnoreCase(properties.chat().provider()))
            throw new ChatException(ChatException.Kind.CONFIGURATION, "No chat adapter is configured for the selected provider");
        int start=prompt.indexOf("<evidence>")+10, end=prompt.indexOf("</evidence>");
        String evidence=start>=10 && end>start?prompt.substring(start,end):"";
        String first=evidence.lines().filter(s->s.startsWith("CONTENT: ")).map(s->s.substring(9).trim()).findFirst().orElse("");
        if(first.isBlank()) return properties.chat().refusalMessage();
        return first.length()<=600?first:first.substring(0,600);
    }
}
