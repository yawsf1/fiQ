package ma.fiq.submission.service.ai;



/** What the rest of fiQ knows about a language model. Groq, OpenRouter and any other vendor sit behind this. */
public interface AiProvider {
    record Reply(String text, int inputTokens, int outputTokens) {}

    class RateLimited extends RuntimeException {
        public final long retryAfterSeconds;

        public RateLimited(long retryAfterSeconds) {
            super("rate limited");
            this.retryAfterSeconds = retryAfterSeconds;
        }
    }

    String name();

    String model();

    /** @param brief for small questions: little room to answer and, where the model allows it, little thinking */
    Reply complete(String system, String user, boolean brief);
}
