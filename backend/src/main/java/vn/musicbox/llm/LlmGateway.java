package vn.musicbox.llm;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import vn.musicbox.llm.LlmResults.AddressResult;
import vn.musicbox.llm.LlmResults.DuplicateVerdict;
import vn.musicbox.llm.LlmResults.PostResult;
import vn.musicbox.llm.LlmResults.PriceListResult;
import vn.musicbox.llm.LlmResults.SearchIntentResult;

/**
 * Port to the language model. Production uses Spring AI; tests use a fake with fixed results.
 * Call failures throw: the worker treats them as transient and retries.
 */
public interface LlmGateway {

    /** Model name, stored in {@code proposals.model}. */
    String model();

    PriceListResult readPriceList(ImageInput image, VenueContext venue);

    /** {@code images}: the post's images in order, possibly none. */
    PostResult readPost(String text, List<ImageInput> images, VenueContext venue);

    DuplicateVerdict judgeDuplicate(VenueBrief a, VenueBrief b, double distanceMeters);

    AddressResult normalizeAddress(String venueName, String rawAddress, String ward);

    /** Reads search filters from a sentence; wards limits the area names the model may answer. Called by the API server. */
    SearchIntentResult parseSearch(String sentence, List<String> wards, LocalDateTime now);

    record ImageInput(byte[] bytes, String mimeType) {
    }

    /** Venue context so the model reuses existing room type names. */
    record VenueContext(String name, String address, List<String> roomTypes, LocalDate postedAt) {
    }

    record VenueBrief(String name, String address, String ward, String phone, String chain) {
    }
}
