package com.tradebrain.autonomous.ai;

public interface AiProvider {
    /** Ask the model and return its raw text. Throws when no answer could be obtained. */
    String complete(String system, String user) throws Exception;
}
