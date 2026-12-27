package ma.fiq.submission.service;

import java.util.List;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.repository.AiCallRepository;
import ma.fiq.submission.service.ai.AiRouter;
import ma.fiq.submission.service.analysis.MediaReader;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;

/** What the administration page shows about the language models: which one answers, and what it costs. */
@Service
public class AiHealthService {
    private final AiRouter ai;
    private final MediaReader media;
    private final Answers answers;
    private final AiCallRepository calls;

    public AiHealthService(AiRouter ai, MediaReader media, Answers answers, AiCallRepository calls) {
        this.ai = ai;
        this.media = media;
        this.answers = answers;
        this.calls = calls;
    }

    public AiHealth health() {
        List<AiCallRepository.Stat> stats = calls.lastDay();
        var providers = ai.providers().stream().map(p -> {
            AiCallRepository.Stat s = stats.stream().filter(x -> x.provider().equals(p.name())).findFirst().orElse(new AiCallRepository.Stat(p.name(), 0, 0, 0, 0, 0));
            return new AiProviderHealth(p.name(), p.model(), true, ai.circuit(p), s.calls(), s.failures(), s.latency(), s.in(), s.out());
        }).toList();
        boolean available = providers.stream().anyMatch(p -> p.circuit().equals("CLOSED") || p.circuit().equals("HALF_OPEN"));
        return new AiHealth(available, available ? "RULES_AI" : "RULES", providers, media.ocrAvailable(), media.speechAvailable(), answers.lastWeek());
    }
}
