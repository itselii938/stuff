package com.yilai.ai.peer;

import com.yilai.ai.peer.IPeerStreamCallback;

interface IPeerInferenceService {
    String getModelsJson();
    boolean startInference(String requestJson, IPeerStreamCallback callback);
    void cancelInference(String requestId);
}
