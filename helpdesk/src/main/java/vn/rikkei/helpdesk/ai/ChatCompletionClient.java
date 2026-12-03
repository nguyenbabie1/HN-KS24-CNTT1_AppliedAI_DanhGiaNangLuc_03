package vn.rikkei.helpdesk.ai;

import java.util.List;

public interface ChatCompletionClient {

    String complete(String systemMessage, String userMessage);

    record Message(String role, String content) {
    }

    record Request(String model, List<Message> messages, ResponseFormat response_format) {
    }

    record ResponseFormat(String type) {
    }

    record Response(List<Choice> choices) {
    }

    record Choice(Message message) {
    }
}
