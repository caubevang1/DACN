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
 * Đọc bài đăng: phân loại (đổi giá, sự kiện, không liên quan) và trích xuất trong một lần gọi mô hình.
 * Sự kiện không ghi ngày bắt đầu lấy ngày đăng; không ghi ngày kết thúc thì tạm cho 30 ngày và đánh dấu suy đoán.
 * Payload: {@code {"sourceId": ...}}.
 */
@Component
@Profile("worker")
public class ReadPostHandler implements JobHandler {

    public static final Set<String> EVENT_TYPES = Set.of("PROMOTION", "TEMP_CLOSED", "HOURS_CHANGE", "OPENING", "OTHER");
    /** Sự kiện không ghi ngày kết thúc: hiển thị tạm trong khoảng này. */
    public static final int GUESSED_EVENT_DAYS = 30;

    private final PipelineRepository repo;
    private final PriceReadRepository priceRepo;
    private final SourceFiles files;
    private final LlmGateway llm;
    private final PriceProposals prices;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ReadPostHandler(PipelineRepository repo, PriceReadRepository priceRepo, SourceFiles files,
            LlmGateway llm, PriceProposals prices, TransactionTemplate tx, Clock clock) {
        this.repo = repo;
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

    /** Nội dung đề xuất EVENT. */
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
        if (!hasText && source.fileKey() == null) {
            throw JobFailedException.permanent("Bài đăng không có nội dung");
        }
        VenueRow venue = repo.venue(source.venueId())
                .orElseThrow(() -> JobFailedException.permanent("Không tìm thấy quán của nguồn"));
        ImageInput image = source.fileKey() == null ? null : files.image(source.fileKey());
        VenueContext context = ExtractPriceHandler.context(priceRepo, venue, source, clock);

        PostResult result = llm.readPost(source.contentText(), image, context);

        String postHash = Hashes.sha256(String.valueOf(venue.id()), String.valueOf(source.contentText()),
                image == null ? "" : Hashes.sha256(image.bytes()));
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

        LocalDate posted = context.postedAt() != null ? context.postedAt() : LocalDate.now(clock);
        LocalDate today = LocalDate.now(clock);
        Map<String, EventContent> events = new LinkedHashMap<>();
        if (result != null && result.events() != null) {
            for (EventItem item : result.events()) {
                EventContent event = normalize(item, posted, result);
                if (event == null || event.endDate().isBefore(today)) {
                    continue;   // thiếu tiêu đề hoặc đã kết thúc: không có gì để hiển thị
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
        tx.executeWithoutResult(s -> {
            proposals.forEach(repo::insertProposal);
            repo.setSourceResult(source.id(), outcome);
        });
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
