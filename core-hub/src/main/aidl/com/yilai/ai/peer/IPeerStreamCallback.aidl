package com.yilai.ai.peer;

oneway interface IPeerStreamCallback {
    void onReasoning(String requestId, String delta);
    void onAnswer(String requestId, String delta);
    void onDone(String requestId, String finishReason, String usedBackend, int evalTokens, long elapsedMs);
    void onError(String requestId, String code, String message);
}
