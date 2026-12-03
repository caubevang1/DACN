package vn.musicbox.ingestion.worker;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.musicbox.ingestion.worker.PipelineRepository.NewProposal;
import vn.musicbox.ingestion.worker.PipelineRepository.SourceRow;
import vn.musicbox.ingestion.worker.PipelineRepository.VenueRow;
import vn.musicbox.notification.service.Notifier;

/**
 * Posts the owner submits (channel OWNER_SUBMIT) skip the admin queue: proposals wait for the owner
 * (AWAITING_OWNER) and the owner is told the result, including "no new information".
 */
@Component
@Profile("worker")
public class OwnerSubmissions {

    public static final String CHANNEL = "OWNER_SUBMIT";

    private final PipelineRepository repo;
    private final Notifier notifier;

    public OwnerSubmissions(PipelineRepository repo, Notifier notifier) {
        this.repo = repo;
        this.notifier = notifier;
    }

    public static boolean fromOwner(SourceRow source, VenueRow venue) {
        return CHANNEL.equals(source.channel()) && venue.ownerId() != null;
    }

    /**
     * Inserts the proposals and sets the source result; call inside the job's transaction.
     * For owner posts, proposals that already existed (same post sent again) count as nothing new.
     */
    public void save(SourceRow source, VenueRow venue, List<NewProposal> proposals, String outcome) {
        boolean owner = fromOwner(source, venue);
        List<Long> ids = new ArrayList<>();
        long prices = 0;
        long events = 0;
        for (NewProposal p : proposals) {
            Optional<Long> id = repo.insertProposal(p, owner ? "AWAITING_OWNER" : "PENDING");
            if (id.isPresent()) {
                ids.add(id.get());
                if ("PRICE_LIST".equals(p.targetType())) {
                    prices++;
                } else {
                    events++;
                }
            }
        }
        String result = owner && "CHANGED".equals(outcome) && ids.isEmpty() ? "NO_NEW_INFO" : outcome;
        repo.setSourceResult(source.id(), result);
        if (!owner) {
            return;
        }
        if (!ids.isEmpty()) {
            notifier.notify(venue.ownerId(), Notifier.CHANGES_TO_CONFIRM,
                    "Bài bạn gửi cho quán " + venue.name() + " có " + describe(prices, events)
                            + " so với dữ liệu đang hiển thị. Hãy xem và xác nhận từng dòng.",
                    ids.getFirst(), "/owner/venues/" + venue.id() + "/confirm");
        } else {
            String text = "NO_NEW_INFO".equals(result)
                    ? "Bài bạn gửi cho quán " + venue.name()
                            + " không có thông tin mới so với dữ liệu đang hiển thị, nên không cần xác nhận gì thêm."
                    : "Hệ thống không tìm thấy bảng giá hay sự kiện trong bài bạn gửi cho quán " + venue.name()
                            + ". Nếu bài có bảng giá, hãy gửi kèm ảnh rõ hơn.";
            notifier.notify(venue.ownerId(), Notifier.OTHER, text, null, "/owner/venues/" + venue.id() + "/submit");
        }
    }

    /** "thay đổi về bảng giá", "2 sự kiện mới", "thay đổi về bảng giá và 1 sự kiện mới". */
    static String describe(long prices, long events) {
        String price = prices > 0 ? "thay đổi về bảng giá" : null;
        String event = events > 0 ? events + " sự kiện mới" : null;
        return price != null && event != null ? price + " và " + event : price != null ? price : event;
    }
}
