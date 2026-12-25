package com.example.qnuquiz.service;

import java.time.Instant;
import java.util.UUID;
import com.example.qnuquiz.repository.*;
import com.example.qnuquiz.security.SecurityUtils;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MediaReadAccessService {
    private final MediaFileRepository media;
    private final QuestionRepository questions;
    private final UserRepository users;
    private final StudentRepository students;
    private final ExamAttemptRepository attempts;

    @Transactional(readOnly = true)
    public void requireRead(String ref) {
        R2StorageService.key(ref);
        var principal = SecurityUtils.getCurrentUser();
        if (principal == null) throw new AccessDeniedException("Login required");
        if (ref.startsWith("r2://qnuquiz/avatars/")) {
            // Avatars are visible to authenticated users in profiles and rankings.
            if (!users.existsByAvatarUrl(ref)) throw new EntityNotFoundException("Media not found");
            return;
        }
        var registered = media.findByFileUrl(ref).orElseThrow(() -> new EntityNotFoundException("Media not found"));
        if (!"questions".equals(registered.getRelatedTable())) throw new AccessDeniedException("Not question media");
        long qid;
        try { qid = Long.parseLong(registered.getRelatedId()); }
        catch (RuntimeException e) { throw new EntityNotFoundException("Media not found"); }
        if (!ref.startsWith("r2://qnuquiz/media/"+qid+"/")) throw new AccessDeniedException("Invalid media ownership");
        var q = questions.findById(qid).orElseThrow(() -> new EntityNotFoundException("Question not found"));
        var exam = q.getExams();
        UUID id = principal.getId();
        var roles = principal.getAuthorities();
        if (roles.stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"))) return;
        if (roles.stream().anyMatch(a -> a.getAuthority().equals("ROLE_TEACHER"))) {
            if ((q.getUsers() != null && id.equals(q.getUsers().getId()))
                    || (exam != null && exam.getUsers() != null && id.equals(exam.getUsers().getId()))) return;
            throw new AccessDeniedException("Not exam owner");
        }
        if (roles.stream().anyMatch(a -> a.getAuthority().equals("ROLE_STUDENT"))
                && exam != null && "PUBLISHED".equalsIgnoreCase(exam.getStatus())
                && exam.getStartTime() != null && exam.getEndTime() != null) {
            var user = users.findById(id).orElseThrow(() -> new AccessDeniedException("Student not found"));
            var student = students.findByUsers(user).orElseThrow(() -> new AccessDeniedException("Student not found"));
            var ownAttempts = attempts.findByExamsIdAndStudentsIdOrderByCreatedAtDesc(exam.getId(),student.getId());
            var now = Instant.now();
            if (!now.isBefore(exam.getStartTime().toInstant())) {
                if (now.isBefore(exam.getEndTime().toInstant()) && !ownAttempts.isEmpty()) return;
                if (ownAttempts.stream().anyMatch(a -> a.isSubmitted())) return;
            }
        }
        throw new AccessDeniedException("No access to question media");
    }
}
