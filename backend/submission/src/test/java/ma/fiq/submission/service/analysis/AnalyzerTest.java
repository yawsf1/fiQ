package ma.fiq.submission.service.analysis;



import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.service.ai.AiAssessment;
import ma.fiq.submission.service.ai.AiRouter;
import org.junit.jupiter.api.Test;

class AnalyzerTest {
    /** fiQ suspects this message but is not sure what to call it. */
    private static final String HESITANT = "Hi, I registered with your number by accident. Could you tell me the digits you just got by SMS?";

    private final ServiceClient intelligence = mock();
    private final AiRouter ai = mock();
    private final DangerousLinks google = mock();
    private final Analyzer analyzer = new Analyzer(new RuleEngine(), new RiskEngine(), ai, null, google, intelligence, "pepper");

    @Test
    void aNameGivenByTheModelStillFindsTheCampaign() {
        var campaign = new CampaignMatch(UUID.randomUUID(), "C", "VERIFIED", 0.4, 0, 71, true);
        when(intelligence.callOr(any(), any())).thenReturn(RiskEngine.Intelligence.NONE, new RiskEngine.Intelligence(List.of(), campaign, "ACCOUNT_TAKEOVER", null));
        when(ai.assess(any(), any(), any())).thenReturn(Optional.of(new AiAssessment(0.9, "ACCOUNT_TAKEOVER", List.of(), "because", "p", "m", "v", "code-mistake")));
        Analysis a = analyzer.analyze(Kind.TEXT, HESITANT, "en", false);
        assertThat(a.scam()).isEqualTo("code-mistake");
        assertThat(a.campaign()).isEqualTo(campaign);
        assertThat(a.campaignVerified()).as("other words are a lead, not proof").isFalse();
        verify(intelligence, times(2)).callOr(any(), any());
        verify(ai, times(1)).assess(any(), any(), any());
    }
}
