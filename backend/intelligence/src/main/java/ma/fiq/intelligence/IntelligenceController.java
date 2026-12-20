package ma.fiq.intelligence;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.Limits;
import ma.fiq.common.security.Actor;
import ma.fiq.common.text.Categories;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.web.PageResult;
import ma.fiq.intelligence.Dto.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
class IntelligenceController {
    private final RadarService radar;
    private final ModerationService moderation;
    private final CampaignService campaigns;

    IntelligenceController(RadarService radar, ModerationService moderation, CampaignService campaigns) {
        this.radar = radar;
        this.moderation = moderation;
        this.campaigns = campaigns;
    }

    @GetMapping("/api/v1/public/radar")
    Radar radar(@RequestParam(defaultValue = "30") @Min(7) @Max(1096) int days, @RequestParam(required = false) Categories category, @RequestParam(defaultValue = "ALL") Source source) {
        return radar.radar(days, category, source);
    }

    @GetMapping("/api/v1/public/campaigns")
    PageResult<CampaignSummary> campaigns(@RequestParam(defaultValue = "") @Size(max = 80) String q, @RequestParam(required = false) Categories category, @RequestParam(required = false) CampaignStatus status,
                                          @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "12") @Min(1) @Max(Limits.PAGE_SIZE_MAX) int size) {
        return radar.campaigns(q, category, status, page, size, false);
    }

    @GetMapping("/api/v1/public/campaigns/{id}")
    CampaignDetail campaign(@PathVariable UUID id) {
        return radar.campaign(id, false);
    }

    @GetMapping("/api/v1/indicators/lookup")
    IndicatorLookup lookup(@RequestParam Indicators.Type type, @RequestParam @Size(max = Limits.INDICATOR_MAX) String value) {
        return moderation.lookup(Actor.current(), type, value);
    }

    @PostMapping("/api/v1/indicators/reports")
    @ResponseStatus(HttpStatus.CREATED)
    IndicatorLookup report(@Valid @RequestBody IndicatorReportRequest r) {
        return moderation.report(Actor.current(), r);
    }

    @PostMapping("/api/v1/indicators/{id}/stance")
    IndicatorResult stance(@PathVariable UUID id, @Valid @RequestBody StanceRequest r) {
        return moderation.stance(Actor.current(), id, r);
    }

    // moderation; the path prefix already requires MODERATOR or ADMIN
    @GetMapping("/api/v1/admin/queue")
    Queue queue() {
        return moderation.queue();
    }

    @GetMapping("/api/v1/admin/campaigns")
    PageResult<CampaignSummary> adminCampaigns(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) CampaignStatus status, @RequestParam(defaultValue = "0") @Min(0) int page) {
        return radar.campaigns(q, null, status, page, 20, true);
    }

    @GetMapping("/api/v1/admin/campaigns/{id}")
    CampaignDetail adminCampaign(@PathVariable UUID id) {
        return radar.campaign(id, true);
    }

    @PutMapping("/api/v1/admin/campaigns/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void edit(@PathVariable UUID id, @Valid @RequestBody CampaignEditRequest r) {
        moderation.edit(Actor.current(), id, r);
    }

    @PostMapping("/api/v1/admin/campaigns/{id}/status/{status}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decide(@PathVariable UUID id, @PathVariable CampaignStatus status, @Valid @RequestBody ModerationRequest r) {
        moderation.decide(Actor.current(), id, status, r.note());
    }

    @GetMapping("/api/v1/admin/reports")
    PageResult<ReportItem> reports(@RequestParam(required = false) UUID campaignId, @RequestParam(defaultValue = "false") boolean unlinked, @RequestParam(defaultValue = "0") @Min(0) int page) {
        return moderation.reports(campaignId, unlinked, page);
    }

    @PostMapping("/api/v1/admin/reports/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reject(@PathVariable UUID id, @Valid @RequestBody ModerationRequest r) {
        moderation.rejectReport(Actor.current(), id, r.note());
    }

    @GetMapping("/api/v1/admin/disputes")
    List<DisputeItem> disputes() {
        return moderation.disputes();
    }

    @PostMapping("/api/v1/admin/disputes/{id}/{decision}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resolve(@PathVariable UUID id, @PathVariable String decision, @Valid @RequestBody ModerationRequest r) {
        if (!decision.equals("accept") && !decision.equals("reject")) throw ma.fiq.common.error.ApiException.notFound();
        moderation.resolve(Actor.current(), id, decision.equals("accept"), r.note());
    }

    @GetMapping("/api/v1/admin/indicators")
    PageResult<IndicatorResult> indicators(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") @Min(0) int page) {
        return moderation.indicators(q, page);
    }

    @PostMapping("/api/v1/admin/indicators/{id}/status/{status}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void indicator(@PathVariable UUID id, @PathVariable IndicatorStatus status, @Valid @RequestBody ModerationRequest r) {
        moderation.setIndicator(Actor.current(), id, status, r.note());
    }

    @GetMapping("/api/v1/admin/audit")
    List<HistoryItem> audit() {
        return radar.history(null, null, true);
    }

    @PostMapping("/internal/intelligence/assess")
    Assessment assess(@RequestBody AssessRequest r) {
        return campaigns.assess(r);
    }
}
