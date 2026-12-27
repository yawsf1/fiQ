package ma.fiq.intelligence.model;



import java.util.UUID;
import ma.fiq.intelligence.model.Dto.*;

/** A campaign that a message may belong to, and why. */
public record Candidate(UUID id, String name, CampaignStatus status, String category, int reports, double similarity, int shared, boolean otherWords) {
    public String linkedBy() {
        return otherWords ? "MEANING" : shared > 0 ? "DETAIL" : "WORDING";
    }

    public Candidate resembling(double similarity, int shared, boolean otherWords) {
        return new Candidate(id, name, status, category, reports, similarity, shared, otherWords);
    }
}
