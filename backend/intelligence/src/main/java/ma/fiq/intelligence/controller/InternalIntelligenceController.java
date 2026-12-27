package ma.fiq.intelligence.controller;

import ma.fiq.intelligence.model.Dto.*;
import ma.fiq.intelligence.service.CampaignService;
import org.springframework.web.bind.annotation.*;

@RestController
class InternalIntelligenceController {
    private final CampaignService campaigns;

    InternalIntelligenceController(CampaignService campaigns) {
        this.campaigns = campaigns;
    }

    @PostMapping("/internal/intelligence/assess")
    Assessment assess(@RequestBody AssessRequest r) {
        return campaigns.assess(r);
    }
}
