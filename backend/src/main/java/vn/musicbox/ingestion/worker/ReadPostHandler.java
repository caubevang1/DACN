package vn.musicbox.ingestion.worker;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import vn.musicbox.ingestion.worker.PipelineRepository.NewProposal;
import vn.musicbox.ingestion.worker.PipelineRepository.SourceRow;
import vn.musicbox.ingestion.worker.PipelineRepository.VenueRow;
import vn.musicbox.ingestion.worker.PriceProposals.Outcome;
import vn.musicbox.ingestion.worker.PriceProposals.Plan;
import vn.musicbox.job.Job;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;
import vn.musicbox.llm.LlmGateway;
import vn.musicbox.llm.LlmGateway.ImageInput;
import vn.musicbox.llm.LlmGateway.VenueContext;
import vn.musicbox.llm.LlmResults.EventItem;
import vn.musicbox.llm.LlmResults.PostResult;
import vn.musicbox.llm.Prompts;
import vn.musicbox.pricing.repository.PriceReadRepository;
import vn.musicbox.venue.service.Slugs;

/**
 * Reads a post (text and every image): classify and extract price list, events and a new weekly schedule in one
 * model call.
 * Missing start date = posted date; missing end date = 30 days, flagged as guessed. Payload: {@code {"sourceId": ...}}.
 */
@Component
@Profile("worker")
public class ReadPostHandler implements JobHandler {

    public static final Set<String> EVENT_TYPES = Set.of("PROMOTION", "TEMP_CLOSED", "HOURS_CHANGE", "OPENING", "OTHER");
    /** Display window for events without an end date. */
    public static final int GUESSED_EVENT_DAYS = 30;

    private final PipelineRepository repo;
    private final PriceReadRepository priceRepo;
    private final SourceFiles files;
    private final LlmGateway llm;
    private final PriceProposals prices;
    private final HoursProposals hours;
    private final OwnerSubmissions owner;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ReadPostHandler(PipelineRepository repo, PriceReadRepository priceRepo, SourceFiles files,
            LlmGateway llm, PriceProposals prices, HoursProposals hours, OwnerSubmissions owner, TransactionTemplate tx,
            Clock clock) {
        this.hours = hours;
        this.repo = repo;
        this.owner = owner;
        this.priceRepo = priceRepo;
        this.files = files;
        this.llm = llm;
        this.prices = prices;
        this.tx = tx;
        this.clock = clock;
    }

    @Override
    public String type() {
        return JobTypes.READ_POST;
    }

    /** EVENT proposal content. */
    public record EventContent(String type, String title, String conditions, LocalDate startDate, LocalDate endDate,
            boolean endGuessed, String category, String reason) {
    }

    @Override
    public void handle(Job job) {
        SourceRow source = repo.source(job.longParam("sourceId"))
                .orElseThrow(() -> JobFailedException.permanent("Không tìm thấy nguồn"));
        if (source.venueId() == null) {
            throw JobFailedException.permanent("Nguồn chưa gắn với quán nào");
        }
        boolean hasText = source.contentText() != null && !source.contentText().isBlank();
        if (!hasText && source.fileKeys().isEmpty()) {
            throw JobFailedException.permanent("Bài đăng không có nội dung");
        }
        VenueRow venue = repo.venue(source.venueId())
                .orElseThrow(() -> JobFailedException.permanent("Không tìm thấy quán của nguồn"));
        List<ImageInput> images = source.fileKeys().stream().map(files::image).toList();
        VenueContext context = ExtractPriceHandler.context(priceRepo, venue, source, clock);

        PostResult result = llm.readPost(source.contentText(), images, context);

        List<String> imageHashes = images.stream().map(i -> Hashes.sha256(i.bytes())).toList();
        String postHash = Hashes.sha256(String.valueOf(venue.id()), String.valueOf(source.contentText()),
                String.join(",", imageHashes));
        List<NewProposal> proposals = new ArrayList<>();
        int known = 0;

        if (result != null && result.priceList() != null) {
            Plan plan = prices.plan(job, source, venue, result.priceList(), llm.model(), Prompts.READ_POST,
                    Hashes.sha256("post-price", postHash));
            plan.proposal().ifPresent(proposals::add);
            if (plan.outcome() == Outcome.NO_NEW_INFO) {
                known++;
            }
        }

        if (result != null && result.openingHours() != null) {
            Plan plan = hours.plan(job, source, venue, result.openingHours(), PriceProposals.clamp(result.confidence()),
                    result.reason(), llm.model(), Prompts.READ_POST, Hashes.sha256("post-hours", postHash));
            plan.proposal().ifPresent(proposals::add);
            if (plan.outcome() == Outcome.NO_NEW_INFO) {
                known++;
            }
        }

        LocalDate posted = context.postedAt() != null ? context.postedAt() : LocalDate.now(clock);
        LocalDate today = LocalDate.now(clock);
        Map<String, EventContent> events = new LinkedHashMap<>();
        if (result != null && result.events() != null) {
            for (EventItem item : result.events()) {
                EventContent event = normalize(item, posted, result);
                if (event == null || event.endDate().isBefore(today)) {
                    continue;   // no title or already ended: nothing to show
                }
                if (repo.eventKnown(venue.id(), event.type(), event.title(), event.startDate())) {
                    known++;
                    continue;
                }
                events.putIfAbsent(Slugs.normalize(event.title()) + "|" + event.startDate(), event);
            }
        }
        for (EventContent event : events.values()) {
            String hash = Hashes.sha256("post-event", postHash, Slugs.normalize(event.title()),
                    String.valueOf(event.startDate()));
            proposals.add(new NewProposal(job.id(), source.id(), venue.id(), "EVENT", null, event,
                    PriceProposals.round(PriceProposals.clamp(result.confidence())), llm.model(), Prompts.READ_POST,
                    hash, venue.dataVersion()));
        }

        String outcome = !proposals.isEmpty() ? "CHANGED" : known > 0 ? "NO_NEW_INFO" : "IRRELEVANT";
        tx.executeWithoutResult(s -> owner.save(source, venue, proposals, outcome));
    }

    static EventContent normalize(EventItem item, LocalDate posted, PostResult result) {
        if (item == null || item.title() == null || item.title().isBlank()) {
            return null;
        }
        String type = item.type() == null ? "OTHER" : item.type().trim().toUpperCase();
        if (!EVENT_TYPES.contains(type)) {
            type = "OTHER";
        }
        LocalDate start = PriceProposals.date(item.startDate());
        if (start == null) {
            start = posted;
        }
        LocalDate end = PriceProposals.date(item.endDate());
        boolean guessed = false;
        if (end == null || end.isBefore(start)) {
            end = start.plusDays(GUESSED_EVENT_DAYS);
            guessed = true;
        }
        String conditions = item.conditions() == null || item.conditions().isBlank() ? null : item.conditions().trim();
        return new EventContent(type, item.title().trim(), conditions, start, end, guessed, result.category(),
                result.reason());
    }
}
