package ma.fiq.submission.service.ai;



import java.util.List;

/**
 * Validated model output. Nothing outside these bounds reaches the risk engine.
 *
 * @param scam one of the names fiQ proposed, or null
 */
public record AiAssessment(double score, String category, List<String> tactics, String explanation, String provider, String model, String promptVersion, String scam) {}
