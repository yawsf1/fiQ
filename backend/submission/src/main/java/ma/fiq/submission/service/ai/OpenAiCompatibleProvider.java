package ma.fiq.submission.service.ai;



import com.openai.errors.RateLimitException;
import java.time.Duration;
import java.util.List;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;

/** Spring AI client for any OpenAI-compatible endpoint. Retries are off here: {@link AiRouter} decides what to try next. */
public class OpenAiCompatibleProvider implements AiProvider {
    private final String name;
    private final String model;
    private final OpenAiChatModel chat;
    private final OpenAiChatOptions brief;

    public OpenAiCompatibleProvider(String name, String baseUrl, String apiKey, String model, Duration timeout) {
        this.name = name;
        this.model = model;
        var options = OpenAiChatOptions.builder();
        options.baseUrl(baseUrl);
        options.apiKey(apiKey);
        options.model(model);
        options.temperature(0.0);
        options.maxTokens(1200);
        options.timeout(timeout);
        options.maxRetries(0);
        options.responseFormat(OpenAiChatModel.ResponseFormat.builder().type(OpenAiChatModel.ResponseFormat.Type.JSON_OBJECT).build());
        var small = options.build().mutate();
        small.maxTokens(700);
        if (model.contains("gpt-oss")) small.reasoningEffort("low"); // other models may refuse the parameter
        this.brief = small.build();
        this.chat = OpenAiChatModel.builder().options(options.build()).build();
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public Reply complete(String system, String user, boolean small) {
        try {
            var response = chat.call(new Prompt(List.of(new SystemMessage(system), new UserMessage(user)), small ? brief : null));
            var usage = response.getMetadata().getUsage();
            String text = response.getResult() == null ? null : response.getResult().getOutput().getText();
            return new Reply(text == null ? "" : text, usage == null ? 0 : usage.getPromptTokens(), usage == null ? 0 : usage.getCompletionTokens());
        } catch (RuntimeException e) {
            for (Throwable t = e; t != null; t = t.getCause()) {
                if (t instanceof RateLimitException limit) {
                    long wait = 60;
                    try {
                        wait = (long) Math.ceil(Double.parseDouble(limit.headers().values("retry-after").getFirst()));
                    } catch (RuntimeException ignored) {
                        // header missing or not numeric: keep the default
                    }
                    throw new RateLimited(Math.clamp(wait, 5, 3600));
                }
            }
            throw e;
        }
    }
}
