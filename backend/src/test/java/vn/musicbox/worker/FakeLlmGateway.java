package vn.musicbox.worker;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

import vn.musicbox.llm.LlmGateway;
import vn.musicbox.llm.LlmResults.AddressResult;
import vn.musicbox.llm.LlmResults.DuplicateVerdict;
import vn.musicbox.llm.LlmResults.PostResult;
import vn.musicbox.llm.LlmResults.PriceListResult;

/** Mô hình giả: mỗi test đặt câu trả lời; ghi lại các lần gọi. */
public class FakeLlmGateway implements LlmGateway {

    public Function<VenueContext, PriceListResult> priceList;
    public BiFunction<String, VenueContext, PostResult> post;
    public BiFunction<VenueBrief, VenueBrief, DuplicateVerdict> duplicate;
    public Function<String, AddressResult> address;
    public final List<String> calls = new ArrayList<>();

    public void reset() {
        priceList = null;
        post = null;
        duplicate = null;
        address = null;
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
    public PostResult readPost(String text, ImageInput image, VenueContext venue) {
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

    private static <T> T require(T f) {
        if (f == null) {
            throw new IllegalStateException("Test chưa đặt câu trả lời cho mô hình giả");
        }
        return f;
    }
}
