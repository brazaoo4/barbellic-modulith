package com.barbellic.coach.internal.llm;

public class LlmClientConfigurationException extends LlmInvocationException {

    public LlmClientConfigurationException(String message, Throwable cause) {
        super(message, false, cause);
    }
}
