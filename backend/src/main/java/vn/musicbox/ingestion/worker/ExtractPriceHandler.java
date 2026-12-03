package vn.musicbox.ingestion.worker;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import vn.musicbox.ingestion.worker.PipelineRepository.SourceRow;
import vn.musicbox.ingestion.worker.PipelineRepository.VenueRow;
import vn.musicbox.ingestion.worker.PriceProposals.Plan;
import vn.musicbox.job.Job;
import vn.musicbox.job.JobFailedException;
import vn.musicbox.job.JobHandler;
import vn.musicbox.job.JobTypes;
import vn.musicbox.llm.LlmGateway;
import vn.musicbox.llm.LlmGateway.ImageInput;
import vn.musicbox.llm.LlmGateway.VenueContext;
import vn.musicbox.llm.LlmResults.PriceListResult;
import vn.musicbox.llm.Prompts;
import vn.musicbox.pricing.repository.PriceReadRepository;

/** Reads a price image into a PRICE_LIST proposal. Payload: {@code {"sourceId": ...}}. */
@Component
@Profile("worker")
public class ExtractPriceHandler implements JobHandler {

    private final PipelineRepository repo;
    private final PriceReadRepository priceRepo;
    private final SourceFiles files;
    private final LlmGateway llm;
    private final PriceProposals prices;
    private final OwnerSubmissions owner;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ExtractPriceHandler(PipelineRepository repo, PriceReadRepository priceRepo, SourceFiles files,
            LlmGateway llm, PriceProposals prices, OwnerSubmissions owner, TransactionTemplate tx, Clock clock) {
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
        return JobTypes.EXTRACT_PRICE;
    }

    @Override
    public void handle(Job job) {
        SourceRow source = repo.source(job.longParam("sourceId"))
                .orElseThrow(() -> JobFailedException.permanent("Không tìm thấy nguồn"));
        if (source.venueId() == null) {
            throw JobFailedException.permanent("Nguồn chưa gắn với quán nào");
        }
        if (source.fileKey() == null) {
            throw JobFailedException.permanent("Nguồn không có ảnh");
        }
        VenueRow venue = repo.venue(source.venueId())
                .orElseThrow(() -> JobFailedException.permanent("Không tìm thấy quán của nguồn"));
        ImageInput image = files.image(source.fileKey());

        // model call outside the transaction
        PriceListResult result = llm.readPriceList(image, context(priceRepo, venue, source, clock));

        String hash = Hashes.sha256("price", String.valueOf(venue.id()), Hashes.sha256(image.bytes()));
        Plan plan = prices.plan(job, source, venue, result, llm.model(), Prompts.EXTRACT_PRICE, hash);
        tx.executeWithoutResult(s -> owner.save(source, venue, plan.proposal().stream().toList(),
                plan.outcome().name()));
    }

    static VenueContext context(PriceReadRepository repo, VenueRow venue, SourceRow source, Clock clock) {
        List<String> roomTypes = repo.roomTypes(venue.id()).values().stream()
                .map(t -> t.name() + " (" + t.minCapacity() + "–" + t.maxCapacity() + " người)")
                .toList();
        OffsetDateTime posted = source.postedAt() != null ? source.postedAt() : source.collectedAt();
        LocalDate postedAt = posted == null ? null : posted.atZoneSameInstant(clock.getZone()).toLocalDate();
        return new VenueContext(venue.name(), venue.address(), roomTypes, postedAt);
    }
}
