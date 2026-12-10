package vn.musicbox.worker;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

import vn.musicbox.llm.LlmGateway;
import vn.musicbox.llm.LlmResults.AddressResult;
import vn.musicbox.llm.LlmResults.DuplicateVerdict;
import vn.musicbox.llm.LlmResults.PostResult;
import vn.musicbox.llm.LlmResults.PriceListResult;
import vn.musicbox.llm.LlmResults.SearchIntentResult;

/** Fake model: each test sets the answers; calls are recorded. */
public class FakeLlmGateway implements LlmGateway {

    public Function<VenueContext, PriceListResult> priceList;
    public BiFunction<String, VenueContext, PostResult> post;
    public BiFunction<VenueBrief, VenueBrief, DuplicateVerdict> duplicate;
    public Function<String, AddressResult> address;
    public Function<String, SearchIntentResult> search;
    public final List<String> calls = new ArrayList<>();

    public void reset() {
        priceList = null;
        post = null;
        duplicate = null;
        address = null;
        search = null;
        calls.clear();
    }

    @Override
    public String model() {
        return "fake-model";
    }

    @Override
    public PriceListResult readPriceList(ImageInput image, VenueContext venue) {
        calls.add("price:" + venue.name());
        return require(priceList).apply(venue);
    }

    @Override
    public PostResult readPost(String text, List<ImageInput> images, VenueContext venue) {
        calls.add("post:" + venue.name());
        return require(post).apply(text, venue);
    }

    @Override
    public DuplicateVerdict judgeDuplicate(VenueBrief a, VenueBrief b, double distanceMeters) {
        calls.add("duplicate:" + a.name() + "|" + b.name());
        return require(duplicate).apply(a, b);
    }

    @Override
    public AddressResult normalizeAddress(String venueName, String rawAddress, String ward) {
        calls.add("address:" + rawAddress);
        return require(address).apply(rawAddress);
    }

    @Override
    public SearchIntentResult parseSearch(String sentence, List<String> wards, LocalDateTime now) {
        calls.add("search:" + sentence);
        return require(search).apply(sentence);
    }

    private static <T> T require(T f) {
        if (f == null) {
            throw new IllegalStateException("No fake model answer set by the test");
        }
        return f;
    }
}
