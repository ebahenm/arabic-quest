// Identify a student's request independently of watch sessions and quiz attempts.
package com.arabicquest.model;

import java.time.LocalDateTime;

public record UnlockRequest(long id, long studentId, long episodeId, LocalDateTime createdAt, Status status) {
    public enum Status { PENDING, APPROVED, DISMISSED }
}
