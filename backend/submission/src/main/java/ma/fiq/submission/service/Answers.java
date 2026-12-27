package ma.fiq.submission.service;

import java.util.List;
import ma.fiq.submission.model.Dto.AiSaving;
import ma.fiq.submission.repository.AllowanceRepository;
import ma.fiq.submission.repository.AnswerCountRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Counts answers given, so the share that needed a paid model is a measured figure. Holds numbers only, never who asked what. */
@Component
public class Answers {
    public static final String CHECK = "CHECK";
    public static final String QUESTION = "QUESTION";
    private final AnswerCountRepository counts;
    private final AllowanceRepository allowances;

    public Answers(AnswerCountRepository counts, AllowanceRepository allowances) {
        this.counts = counts;
        this.allowances = allowances;
    }

    public void count(String kind) {
        counts.add(kind);
    }

    public List<AiSaving> lastWeek() {
        return counts.lastWeek();
    }

    @Scheduled(fixedDelay = 3_600_000)
    public void forget() {
        allowances.forgetOld();
        counts.forgetOld();
    }
}
