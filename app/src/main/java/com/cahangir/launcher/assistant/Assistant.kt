package com.cahangir.launcher.assistant

/**
 * Integration boundary for the Cahangir assistant.
 *
 * The real implementation will talk to a dedicated, limited *client* API exposed by
 * the separately hosted Cahangir backend. Rules for that future work:
 *  - never embed API keys, admin tokens or other secrets in the APK;
 *  - authenticate per user/device with revocable, least-privilege credentials;
 *  - the backend project itself is out of scope for this repository.
 *
 * Until then [OfflineAssistantClient] is used and the app has no INTERNET permission.
 */
interface AssistantClient {
    val isConnected: Boolean
    suspend fun ask(prompt: String): AssistantReply
}

sealed interface AssistantReply {
    data class Answer(val text: String) : AssistantReply
    data object NotConnected : AssistantReply
}

object OfflineAssistantClient : AssistantClient {
    override val isConnected = false
    override suspend fun ask(prompt: String): AssistantReply = AssistantReply.NotConnected
}
