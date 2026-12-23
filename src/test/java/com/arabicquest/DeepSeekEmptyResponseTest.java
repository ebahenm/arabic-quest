// Check the quiz completion budget and bounded retries without sending any provider requests.
package com.arabicquest;

import com.arabicquest.service.DeepSeekClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeepSeekEmptyResponseTest {
    private final DeepSeekClient client = new DeepSeekClient(new ObjectMapper());
    private final RestTemplate http = mock(RestTemplate.class);
    private static final String EMPTY = """
            {"choices":[{"finish_reason":"length","message":{"content":null,"reasoning_content":"private notes"}}],
             "usage":{"prompt_tokens":21,"completion_tokens":4096,"total_tokens":4117}}
            """;

    DeepSeekEmptyResponseTest() {
        client.setApiKey(UUID.randomUUID().toString());
        client.setRestTemplate(http);
    }

    @Test
    void lengthLimitReportsUsageWithoutReasoningOrPrompt() {
        assertThat(client.getModel()).isEqualTo("deepseek-chat");
        client.setModel("deepseek-reasoner");
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok(EMPTY));
        assertThatThrownBy(() -> client.callChatJson("system", "secret passage", 8192))
                .hasMessageContaining("model=deepseek-reasoner").hasMessageContaining("finish_reason=length")
                .hasMessageContaining("prompt_tokens=21").hasMessageContaining("completion_tokens=4096")
                .hasMessageContaining("total_tokens=4117").hasMessageContaining("reasoning_content=true")
                .hasMessageNotContaining("private notes").hasMessageNotContaining("secret passage");
        verify(http, times(2)).exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class));
    }

    @Test
    void blankContentCanRecoverOnce() {
        client.setMaxAttempts(1);
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok(EMPTY.replace("null", "\"  \"")))
                .thenReturn(ResponseEntity.ok("""
                        {"choices":[{"finish_reason":"stop","message":{"content":"{}"}}]}
                        """));
        assertThat(client.callChatJson("system", "text", 500)).isEqualTo("{}");
        verify(http, times(2)).exchange(anyString(), eq(HttpMethod.POST),
                argThat((HttpEntity<?> request) -> request.getBody().toString().contains("\"max_tokens\":4096")), eq(String.class));
    }
}
