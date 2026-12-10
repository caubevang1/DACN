package vn.musicbox.venue.service;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import vn.musicbox.shared.audit.AuditService;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.venue.dto.AdminVenueDtos.AdminVenueFilter;
import vn.musicbox.venue.dto.AdminVenueDtos.AdminVenuePage;
import vn.musicbox.venue.dto.AdminVenueDtos.ChainOption;
import vn.musicbox.venue.dto.AdminVenueDtos.CreatedRow;
import vn.musicbox.venue.dto.AdminVenueDtos.ImportReport;
import vn.musicbox.venue.dto.AdminVenueDtos.RowError;
import vn.musicbox.venue.dto.AdminVenueDtos.SkippedRow;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueEditView;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueForm;
import vn.musicbox.venue.repository.VenueWriteRepository;
import vn.musicbox.venue.repository.VenueWriteRepository.VenueValues;

/** Admin create, edit and CSV import of venues. Every change is audited. */
@Service
public class VenueAdminService {

    /** CSV columns in template order; only name is required. */
    public static final List<String> CSV_COLUMNS = List.of("name", "address", "ward", "lat", "lng", "phone", "chain", "fanpage");
    static final int MAX_IMPORT_ROWS = 1000;

    private final VenueWriteRepository venues;
    private final VenueAvatarService avatars;
    private final AuditService audit;
    private final Validator validator;

    public VenueAdminService(VenueWriteRepository venues, VenueAvatarService avatars, AuditService audit,
            Validator validator) {
        this.venues = venues;
        this.avatars = avatars;
        this.audit = audit;
        this.validator = validator;
    }

    @Transactional(readOnly = true)
    public AdminVenuePage list(String q, String status, String ward, boolean missingLocation, boolean hasOwner, int page,
            int size) {
        return venues.list(new AdminVenueFilter(blankToNull(q), blankToNull(status), blankToNull(ward), missingLocation,
                hasOwner), page, size);
    }

    @Transactional(readOnly = true)
    public VenueEditView get(long id) {
        return venues.findForEdit(id).orElseThrow(VenueAdminService::notFound);
    }

    @Transactional(readOnly = true)
    public List<ChainOption> chains() {
        return venues.chains();
    }

    @Transactional
    public VenueEditView create(long actorId, VenueForm form) {
        VenueValues values = values(form, "ACTIVE");
        String slug = uniqueSlug(form.name(), Set.of());
        long id = venues.insert(slug, values);
        setFanpage(id, form.fanpageUrl());
        VenueEditView created = get(id);
        audit.record(actorId, "VENUE_CREATED", "venue", id, null, snapshot(created));
        return created;
    }

    @Transactional
    public VenueEditView update(long actorId, long id, VenueForm form) {
        if (form.dataVersion() == null) {
            throw ApiException.badRequest("DATA_VERSION_REQUIRED", "Thiếu phiên bản dữ liệu của quán");
        }
        VenueEditView before = get(id);
        if ("MERGED".equals(before.status())) {
            throw ApiException.conflict("VENUE_MERGED", "Quán đã được gộp vào quán khác, không sửa được");
        }
        VenueValues values = values(form, before.status());
        if (!venues.update(id, form.dataVersion(), values)) {
            throw ApiException.conflict("VENUE_VERSION_CONFLICT",
                    "Dữ liệu quán vừa được người khác sửa, vui lòng tải lại trang");
        }
        setFanpage(id, form.fanpageUrl());
        VenueEditView after = get(id);
        Map<String, Object> b = snapshot(before);
        Map<String, Object> a = snapshot(after);
        Map<String, Object> changedBefore = new LinkedHashMap<>();
        Map<String, Object> changedAfter = new LinkedHashMap<>();
        a.forEach((k, v) -> {
            if (!Objects.equals(b.get(k), v)) {
                changedBefore.put(k, b.get(k));
                changedAfter.put(k, v);
            }
        });
        audit.record(actorId, "VENUE_UPDATED", "venue", id, changedBefore, changedAfter);
        return after;
    }

    /** Shows, hides or closes a venue (bulk action of the venue list). */
    @Transactional
    public void setStatus(long actorId, long id, String status) {
        VenueEditView before = get(id);
        if ("MERGED".equals(before.status())) {
            throw ApiException.conflict("VENUE_MERGED", "Quán đã được gộp vào quán khác, không sửa được");
        }
        if (status.equals(before.status())) {
            throw ApiException.conflict("VENUE_STATUS_UNCHANGED", "Quán đã ở trạng thái này");
        }
        venues.setStatus(id, status).orElseThrow(() -> ApiException.conflict("VENUE_VERSION_CONFLICT",
                "Dữ liệu quán vừa được người khác sửa, vui lòng tải lại trang"));
        audit.record(actorId, "VENUE_UPDATED", "venue", id, Map.of("status", before.status()), Map.of("status", status));
    }

    /** Fanpage plus its picture: the old page's picture is dropped and the new one fetched. */
    private void setFanpage(long venueId, String pageUrl) {
        avatars.fanpageChanged(venueId, venues.setFanpage(venueId, blankToNull(pageUrl)));
    }

    /** CSV import: the first pass validates every row; only without errors and not a dry run is the whole file written in one transaction. */
    @Transactional
    public ImportReport importCsv(long actorId, byte[] content, boolean dryRun) {
        List<CSVRecord> records = parse(content);
        if (records.size() > MAX_IMPORT_ROWS) {
            throw ApiException.badRequest("CSV_TOO_LARGE", "Mỗi lần nhập tối đa " + MAX_IMPORT_ROWS + " dòng");
        }

        List<PlannedRow> planned = new ArrayList<>();
        List<SkippedRow> skipped = new ArrayList<>();
        List<RowError> errors = new ArrayList<>();
        Set<String> seenInFile = new HashSet<>();
        Set<String> reservedSlugs = new HashSet<>();
        Map<String, String> newChains = new HashMap<>();   // normalized name -> new chain slug

        for (CSVRecord r : records) {
            long line = r.getRecordNumber() + 1;            // line 1 is the header
            VenueForm form;
            try {
                form = new VenueForm(col(r, "name"), col(r, "address"), col(r, "ward"), number(r, "lat"),
                        number(r, "lng"), col(r, "phone"), null, null, col(r, "fanpage"), null, null);
            } catch (NumberFormatException e) {
                errors.add(new RowError(line, col(r, "name"), col(r, "address"), col(r, "ward"),
                        "Tọa độ phải là số (dùng dấu chấm thập phân)"));
                continue;
            }
            List<String> problems = violations(form);
            if (!problems.isEmpty()) {
                errors.add(new RowError(line, form.name(), form.address(), form.ward(), String.join("; ", problems)));
                continue;
            }
            String key = Slugs.normalize(form.name()) + "|" + Slugs.normalize(Objects.requireNonNullElse(form.address(), ""));
            var existing = venues.findDuplicate(form.name(), form.address());
            if (existing.isPresent()) {
                skipped.add(new SkippedRow(line, form.name(), "Trùng quán đã có: " + existing.get()));
                continue;
            }
            if (!seenInFile.add(key)) {
                skipped.add(new SkippedRow(line, form.name(), "Trùng một dòng phía trên trong tệp"));
                continue;
            }

            String chainName = col(r, "chain");
            String chainSlug = null;
            boolean newChain = false;
            if (chainName != null) {
                String normalized = Slugs.normalize(chainName);
                var chain = venues.chainByNormalizedName(normalized);
                if (chain.isPresent()) {
                    chainSlug = chain.get().slug();
                } else {
                    chainSlug = newChains.computeIfAbsent(normalized, n -> uniqueChainSlug(chainName, newChains.values()));
                    newChain = true;
                }
            }
            String slug = uniqueSlug(form.name(), reservedSlugs);
            reservedSlugs.add(slug);
            planned.add(new PlannedRow(line, form, slug, chainName, chainSlug, newChain));
        }

        List<CreatedRow> created = planned.stream()
                .map(p -> new CreatedRow(p.line(), p.form().name(), p.slug(), p.form().address(), p.form().ward(),
                        p.chainName(), p.newChain(), p.form().lat() != null && p.form().lng() != null))
                .toList();
        ImportReport report = new ImportReport(dryRun, records.size(), created, skipped, errors);
        // rows with errors are left out; the valid ones are imported
        if (dryRun || planned.isEmpty()) {
            return report;
        }

        Map<String, Long> chainIds = new HashMap<>();
        for (PlannedRow p : planned) {
            Long chainId = null;
            if (p.chainSlug() != null) {
                chainId = chainIds.computeIfAbsent(p.chainSlug(), s -> p.newChain()
                        ? venues.insertChain(p.chainName().trim(), Slugs.normalize(p.chainName()), s)
                        : venues.chainIdBySlug(s).orElseThrow());
            }
            VenueForm f = p.form();
            long id = venues.insert(p.slug(), new VenueValues(f.name().trim(), blankToNull(f.address()),
                    blankToNull(f.ward()), f.lat(), f.lng(), normalizePhone(f.phone()), "ACTIVE", chainId, 60));
            setFanpage(id, f.fanpageUrl());
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("created", created.size());
        summary.put("skipped", skipped.size());
        summary.put("errors", errors.size());
        summary.put("slugs", created.stream().map(CreatedRow::slug).toList());
        audit.record(actorId, "VENUE_IMPORTED", "venue", null, null, summary);
        return report;
    }

    // ---------------------------------------------------------------- helpers

    private record PlannedRow(long line, VenueForm form, String slug, String chainName, String chainSlug,
            boolean newChain) {
    }

    private VenueValues values(VenueForm form, String defaultStatus) {
        Long chainId = null;
        if (blankToNull(form.chainSlug()) != null) {
            chainId = venues.chainIdBySlug(form.chainSlug().trim())
                    .orElseThrow(() -> ApiException.badRequest("CHAIN_NOT_FOUND", "Chuỗi quán không tồn tại"));
        }
        String status = blankToNull(form.status()) != null ? form.status() : defaultStatus;
        int minBooking = form.minBookingMinutes() != null ? form.minBookingMinutes() : 60;
        return new VenueValues(form.name().trim(), blankToNull(form.address()), blankToNull(form.ward()), form.lat(),
                form.lng(), normalizePhone(form.phone()), status, chainId, minBooking);
    }

    private String uniqueSlug(String name, Set<String> reserved) {
        String base = Slugs.slugify(name);
        String slug = base;
        for (int n = 2; reserved.contains(slug) || venues.slugExists(slug); n++) {
            slug = base + "-" + n;
        }
        return slug;
    }

    private String uniqueChainSlug(String name, java.util.Collection<String> reserved) {
        String base = Slugs.slugify(name);
        String slug = base;
        for (int n = 2; reserved.contains(slug) || venues.chainSlugExists(slug); n++) {
            slug = base + "-" + n;
        }
        return slug;
    }

    private List<String> violations(VenueForm form) {
        return validator.validate(form).stream()
                .sorted(Comparator.comparing(v -> v.getPropertyPath().toString()))
                .map(ConstraintViolation::getMessage)
                .distinct()
                .toList();
    }

    private static List<CSVRecord> parse(byte[] content) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
        } catch (CharacterCodingException e) {
            throw ApiException.badRequest("CSV_ENCODING", "Tệp phải lưu bằng mã UTF-8");
        }
        if (text.startsWith("﻿")) {
            text = text.substring(1);                       // Excel saves "CSV UTF-8" with a BOM
        }
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setTrim(true)
                .setIgnoreEmptyLines(true)
                .get();
        try (CSVParser parser = CSVParser.parse(new StringReader(text), format)) {
            List<String> headers = parser.getHeaderNames().stream().map(h -> h.trim().toLowerCase()).toList();
            if (!headers.contains("name")) {
                throw ApiException.badRequest("CSV_HEADER", "Dòng đầu tiên phải là tiêu đề cột, có ít nhất cột name. "
                        + "Các cột: " + String.join(",", CSV_COLUMNS));
            }
            return parser.getRecords();
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            throw ApiException.badRequest("CSV_INVALID", "Không đọc được tệp CSV: " + e.getMessage());
        }
    }

    private static String col(CSVRecord r, String name) {
        for (Map.Entry<String, String> e : r.toMap().entrySet()) {
            if (e.getKey().trim().equalsIgnoreCase(name)) {
                return blankToNull(e.getValue());
            }
        }
        return null;
    }

    private static Double number(CSVRecord r, String name) {
        String v = col(r, name);
        return v == null ? null : Double.valueOf(v);
    }

    private static String normalizePhone(String phone) {
        String p = blankToNull(phone);
        return p == null ? null : p.replaceAll("\\s+", " ");
    }

    private static Map<String, Object> snapshot(VenueEditView v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("address", v.address());
        m.put("ward", v.ward());
        m.put("lat", v.lat());
        m.put("lng", v.lng());
        m.put("phone", v.phone());
        m.put("status", v.status());
        m.put("chain", v.chainSlug());
        m.put("fanpage", v.fanpageUrl());
        m.put("minBookingMinutes", v.minBookingMinutes());
        return m;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ApiException notFound() {
        return ApiException.notFound("VENUE_NOT_FOUND", "Không tìm thấy quán");
    }
}
