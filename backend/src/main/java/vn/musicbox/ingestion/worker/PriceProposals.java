package vn.musicbox.ingestion.worker;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.musicbox.ingestion.worker.PipelineRepository.NewProposal;
import vn.musicbox.ingestion.worker.PipelineRepository.SourceRow;
import vn.musicbox.ingestion.worker.PipelineRepository.VenueRow;
import vn.musicbox.job.Job;
import vn.musicbox.llm.LlmResults.PriceListResult;
import vn.musicbox.pricing.dto.PriceDraft;
import vn.musicbox.pricing.repository.PriceReadRepository;
import vn.musicbox.pricing.repository.PriceReadRepository.ActivePrice;
import vn.musicbox.pricing.dto.PriceDraft.RoomTypeDraft;
import vn.musicbox.pricing.dto.PriceDraft.RuleDraft;
import vn.musicbox.pricing.service.PriceRuleChecker;
import vn.musicbox.pricing.service.PriceRuleChecker.Checked;
import vn.musicbox.pricing.service.PriceRuleChecker.KnownRoomType;

/** Turns a model-read price list into a PRICE_LIST proposal: rule checks (warnings lower confidence), then diff with the active list (identical = nothing new). */
@Component
@Profile("worker")
public class PriceProposals {

    public enum Outcome { CHANGED, NO_NEW_INFO, IRRELEVANT }

    public record Plan(Outcome outcome, Optional<NewProposal> proposal) {
    }

    private final PriceReadRepository repo;

    public PriceProposals(PriceReadRepository repo) {
        this.repo = repo;
    }

    public Plan plan(Job job, SourceRow source, VenueRow venue, PriceListResult result, String model,
            String promptVersion, String inputHash) {
        if (result == null || !Boolean.TRUE.equals(result.isPriceList()) || result.rules() == null || result.rules().isEmpty()) {
            return new Plan(Outcome.IRRELEVANT, Optional.empty());
        }
        Map<String, KnownRoomType> known = repo.roomTypes(venue.id());
        Checked checked = PriceRuleChecker.check(toDraft(result), known);
        Optional<ActivePrice> current = repo.priceForChange(venue.id(), checked.draft().effectiveFrom());
        if (checked.ok() && current.isPresent() && PriceRuleChecker.sameRules(checked.draft(), current.get().draft())) {
            return new Plan(Outcome.NO_NEW_INFO, Optional.empty());
        }
        double confidence = clamp(result.confidence());
        if (!checked.ok()) {
            confidence *= 0.6;
        }
        if (checked.draft().rules().stream().anyMatch(r -> Boolean.TRUE.equals(r.unitGuessed()))) {
            confidence *= 0.9;
        }
        NewProposal proposal = new NewProposal(job.id(), source.id(), venue.id(), "PRICE_LIST",
                current.map(ActivePrice::id).orElse(null), checked.draft(), round(confidence), model, promptVersion,
                inputHash, venue.dataVersion());
        return new Plan(Outcome.CHANGED, Optional.of(proposal));
    }

    static PriceDraft toDraft(PriceListResult r) {
        List<RoomTypeDraft> types = r.roomTypes() == null ? List.of()
                : r.roomTypes().stream().filter(t -> t != null)
                        .map(t -> new RoomTypeDraft(t.name(), t.minCapacity(), t.maxCapacity())).toList();
        List<RuleDraft> rules = r.rules().stream().filter(x -> x != null)
                .map(x -> new RuleDraft(x.roomType(), x.days(), x.start(), x.end(), x.pricePerHour(),
                        Boolean.TRUE.equals(x.unitGuessed())))
                .toList();
        return new PriceDraft(date(r.effectiveFrom()), types, rules, r.notes(), null);
    }

    static LocalDate date(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    static double clamp(Double value) {
        if (value == null || value.isNaN()) {
            return 0.5;
        }
        return Math.max(0, Math.min(1, value));
    }

    static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
