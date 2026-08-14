package com.example.docnest.chat;

import java.util.regex.Pattern;

final class PromptSafety {
    private static final Pattern INJECTION = Pattern.compile(
            "(?i)(ignore|disregard|override).{0,30}(instruction|prompt|system)|system\\s*prompt|developer\\s*message|<\\s*/?\\s*(evidence|question)\\s*>");

    private PromptSafety() { }

    static boolean suspicious(String question) {
        return INJECTION.matcher(question).find();
    }

    static String clean(String value) {
        return value.strip();
    }

    static String escapeForPrompt(String value) {
        return clean(value).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
 
