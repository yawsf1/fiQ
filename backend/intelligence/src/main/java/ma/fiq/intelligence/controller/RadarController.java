package ma.fiq.intelligence.controller;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import ma.fiq.common.Limits;
import ma.fiq.common.text.Categories;
import ma.fiq.common.web.PageResult;
import ma.fiq.intelligence.model.Dto.*;
import ma.fiq.intelligence.service.RadarService;
import org.springframework.web.bind.annotation.*;

@RestController
class RadarController {
    private final RadarService radar;

    RadarController(RadarService radar) {
        this.radar = radar;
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
}
