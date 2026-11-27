package vn.musicbox.venue.controller;

import java.io.IOException;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import vn.musicbox.shared.exception.ApiException;
import vn.musicbox.shared.security.CurrentUser;
import vn.musicbox.venue.dto.AdminVenueDtos.AdminVenuePage;
import vn.musicbox.venue.dto.AdminVenueDtos.ChainOption;
import vn.musicbox.venue.dto.AdminVenueDtos.ImportReport;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueEditView;
import vn.musicbox.venue.dto.AdminVenueDtos.VenueForm;
import vn.musicbox.venue.service.VenueAdminService;

/** Quản trị quán: danh sách mọi trạng thái, thêm, sửa, nhập CSV. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
@Validated
public class AdminVenueController {

    private final VenueAdminService admin;

    public AdminVenueController(VenueAdminService admin) {
        this.admin = admin;
    }

    @GetMapping("/api/admin/venues")
    public AdminVenuePage list(@RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return admin.list(q, status, page, size);
    }

    @GetMapping("/api/admin/venues/{id}")
    public VenueEditView get(@PathVariable long id) {
        return admin.get(id);
    }

    @PostMapping("/api/admin/venues")
    public ResponseEntity<VenueEditView> create(@Valid @RequestBody VenueForm form) {
        return ResponseEntity.status(HttpStatus.CREATED).body(admin.create(CurrentUser.id(), form));
    }

    @PutMapping("/api/admin/venues/{id}")
    public VenueEditView update(@PathVariable long id, @Valid @RequestBody VenueForm form) {
        return admin.update(CurrentUser.id(), id, form);
    }

    @GetMapping("/api/admin/chains")
    public List<ChainOption> chains() {
        return admin.chains();
    }

    /** Chạy thử (mặc định) chỉ trả báo cáo; ghi thật mà tệp còn lỗi thì trả 400 kèm báo cáo, không ghi dòng nào. */
    @PostMapping(path = "/api/admin/venues/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportReport> importCsv(@RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "true") boolean dryRun) throws IOException {
        if (file.isEmpty()) {
            throw ApiException.badRequest("CSV_EMPTY", "Tệp CSV trống");
        }
        ImportReport report = admin.importCsv(CurrentUser.id(), file.getBytes(), dryRun);
        boolean failed = !dryRun && !report.errors().isEmpty();
        return ResponseEntity.status(failed ? HttpStatus.BAD_REQUEST : HttpStatus.OK).body(report);
    }
}
