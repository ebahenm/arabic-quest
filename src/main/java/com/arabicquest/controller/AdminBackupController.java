// Admin-only controller serving full downloadable JSON and CSV backups plus restore guidance.
package com.arabicquest.controller;

import com.arabicquest.service.AdminBackupService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/backups")
public class AdminBackupController {

    private final AdminBackupService backupService;

    public AdminBackupController(AdminBackupService backupService) {
        this.backupService = backupService;
    }

    @GetMapping("/info")
    public ResponseEntity<Map<String, String>> getBackupInfo() {
        return ResponseEntity.ok(Map.of("restoreNote", AdminBackupService.RESTORE_NOTE));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportAllData(@RequestParam(defaultValue = "json") String format) {
        String date = LocalDate.now().toString();
        if ("csv".equalsIgnoreCase(format)) {
            byte[] bytes = backupService.exportAsCsvBytes();
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"turathtona-backup-" + date + ".csv\"")
                    .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                    .body(bytes);
        }
        byte[] bytes = backupService.exportAsJsonBytes();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"turathtona-backup-" + date + ".json\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(bytes);
    }
}
