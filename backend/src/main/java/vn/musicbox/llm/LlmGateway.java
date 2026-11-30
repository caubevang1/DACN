package vn.musicbox.llm;

import java.time.LocalDate;
import java.util.List;

import vn.musicbox.llm.LlmResults.AddressResult;
import vn.musicbox.llm.LlmResults.DuplicateVerdict;
import vn.musicbox.llm.LlmResults.PostResult;
import vn.musicbox.llm.LlmResults.PriceListResult;

/**
 * Cổng gọi mô hình ngôn ngữ. Bản thật là Gemini qua Spring AI; test thay bằng bản giả trả kết quả cố định.
 * Lỗi gọi mô hình ném ngoại lệ: worker coi là lỗi tạm thời và thử lại.
 */
public interface LlmGateway {

    /** Tên mô hình, ghi vào {@code proposals.model}. */
    String model();

    PriceListResult readPriceList(ImageInput image, VenueContext venue);

    PostResult readPost(String text, ImageInput image, VenueContext venue);

    DuplicateVerdict judgeDuplicate(VenueBrief a, VenueBrief b, double distanceMeters);

    AddressResult normalizeAddress(String venueName, String rawAddress, String ward);

    record ImageInput(byte[] bytes, String mimeType) {
    }

    /** Ngữ cảnh quán để mô hình dùng đúng tên loại phòng đã có. */
    record VenueContext(String name, String address, List<String> roomTypes, LocalDate postedAt) {
    }

    record VenueBrief(String name, String address, String ward, String phone, String chain) {
    }
}
