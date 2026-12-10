package vn.musicbox.ingestion.worker;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.musicbox.ingestion.worker.PipelineRepository.NewProposal;
import vn.musicbox.ingestion.worker.PipelineRepository.SourceRow;
import vn.musicbox.ingestion.worker.PipelineRepository.VenueRow;
import vn.musicbox.ingestion.worker.PriceProposals.Outcome;
import vn.musicbox.ingestion.worker.PriceProposals.Plan;
import vn.musicbox.job.Job;
import vn.musicbox.llm.LlmResults.HoursItem;
import vn.musicbox.llm.LlmResults.OpeningHoursResult;
import vn.musicbox.venue.dto.HourRange;
import vn.musicbox.venue.dto.OpeningHoursDraft;
import vn.musicbox.venue.repository.OpeningHoursRepository;
import vn.musicbox.venue.service.OpeningHoursRules;

/**
 * Turns a model-read weekly schedule into an OPENING_HOURS proposal. An invalid schedule (overlaps, bad times) is
 * dropped as a misread; the same schedule as now is nothing new.
 */
@Component
@Profile("worker")
public class HoursProposals {

    private final OpeningHoursRepository hours;

    public HoursProposals(OpeningHoursRepository hours) {
        this.hours = hours;
    }

    public Plan plan(Job job, SourceRow source, VenueRow venue, OpeningHoursResult result, double confidence,
            String reason, String model, String promptVersion, String inputHash) {
        List<HourRange> ranges = ranges(result);
        if (ranges.isEmpty() || !OpeningHoursRules.problems(ranges).isEmpty()) {
            return new Plan(Outcome.IRRELEVANT, Optional.empty());
        }
        List<HourRange> proposed = OpeningHoursRules.sorted(ranges);
        if (proposed.equals(hours.list(venue.id()))) {
            return new Plan(Outcome.NO_NEW_INFO, Optional.empty());
        }
        OpeningHoursDraft draft = new OpeningHoursDraft(proposed, PriceProposals.date(result.effectiveFrom()), reason);
        return new Plan(Outcome.CHANGED, Optional.of(new NewProposal(job.id(), source.id(), venue.id(),
                "OPENING_HOURS", null, draft, PriceProposals.round(PriceProposals.clamp(confidence)), model,
                promptVersion, inputHash, venue.dataVersion())));
    }

    /** One range per listed day; duplicates removed. */
    static List<HourRange> ranges(OpeningHoursResult result) {
        if (result == null || result.ranges() == null) {
            return List.of();
        }
        Set<HourRange> out = new LinkedHashSet<>();
        for (HoursItem item : result.ranges()) {
            if (item == null || item.days() == null || item.open() == null || item.close() == null) {
                continue;
            }
            for (Integer day : item.days()) {
                if (day != null) {
                    out.add(new HourRange(day, item.open().trim(), item.close().trim()));
                }
            }
        }
        return new ArrayList<>(out);
    }
}
