package com.example.qnuquiz.service.impl;

import com.example.qnuquiz.dto.media.CreateMediaFileRequest;
import com.example.qnuquiz.dto.media.MediaFileDto;
import com.example.qnuquiz.entity.MediaFiles;
import com.example.qnuquiz.entity.Questions;
import com.example.qnuquiz.entity.Users;
import com.example.qnuquiz.repository.MediaFileRepository;
import com.example.qnuquiz.repository.QuestionRepository;
import com.example.qnuquiz.repository.UserRepository;
import com.example.qnuquiz.security.SecurityUtils;
import com.example.qnuquiz.service.MediaFileService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaFileServiceImpl implements MediaFileService {

    private final MediaFileRepository mediaFileRepository;
    private final QuestionRepository questionRepository;
    private final UserRepository userRepository;
    private final com.example.qnuquiz.service.R2StorageService storage;

    private Questions requireEditor(Long questionId) {
        var user = SecurityUtils.getCurrentUser();
        if (user == null) throw new org.springframework.security.access.AccessDeniedException("Login required");
        var question = questionRepository.findById(questionId)
                .orElseThrow(() -> new EntityNotFoundException("Question not found"));
        boolean admin = user.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        boolean teacher = user.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_TEACHER"));
        if (!admin && (!teacher || question.getUsers() == null || !user.getId().equals(question.getUsers().getId())))
            throw new org.springframework.security.access.AccessDeniedException("Not question owner");
        return question;
    }

    @Override
    @org.springframework.cache.annotation.CacheEvict(value="allQuestionsOfExam",allEntries=true)
    @Transactional
    public MediaFileDto uploadMediaFile(Long questionId, org.springframework.web.multipart.MultipartFile file, String description) {
        requireEditor(questionId);
        var user = userRepository.findById(SecurityUtils.getCurrentUserId()).orElseThrow();
        var uploaded = storage.upload(file, "media/"+questionId, false);
        MediaFiles mediaFile = new MediaFiles();
        mediaFile.setFileName(uploaded.name());
        mediaFile.setFileUrl(uploaded.ref());
        mediaFile.setMimeType(uploaded.mime());
        mediaFile.setSizeBytes(uploaded.size());
        mediaFile.setUsers(user);
        mediaFile.setRelatedTable("questions");
        mediaFile.setRelatedId(String.valueOf(questionId));
        mediaFile.setDescription(description);
        mediaFile.setCreatedAt(new Timestamp(System.currentTimeMillis()));
        return toDto(mediaFileRepository.saveAndFlush(mediaFile));
    }

    @Override
    @org.springframework.cache.annotation.CacheEvict(value="allQuestionsOfExam",allEntries=true)
    @Transactional
    public MediaFileDto createMediaFile(CreateMediaFileRequest request) {
        requireEditor(request.getQuestionId());
        if (com.example.qnuquiz.service.R2StorageService.isReference(request.getFileUrl()))
            throw new IllegalArgumentException("Use the multipart upload endpoint for R2");
        var currentUserId = SecurityUtils.getCurrentUserId();
        Users user = null;
        if (currentUserId != null) {
            user = userRepository.findById(currentUserId)
                    .orElse(null);
        }

        if (!questionRepository.existsById(request.getQuestionId())) {
            throw new EntityNotFoundException("Question not found with id: " + request.getQuestionId());
        }

        MediaFiles mediaFile = new MediaFiles();
        mediaFile.setFileName(request.getFileName());
        mediaFile.setFileUrl(request.getFileUrl());
        mediaFile.setMimeType(request.getMimeType());
        mediaFile.setSizeBytes(request.getSizeBytes());
        mediaFile.setUsers(user);
        mediaFile.setRelatedTable("questions");
        mediaFile.setRelatedId(String.valueOf(request.getQuestionId()));
        mediaFile.setDescription(request.getDescription());
        mediaFile.setCreatedAt(new Timestamp(System.currentTimeMillis()));

        MediaFiles saved = mediaFileRepository.save(mediaFile);
        log.info("Media file created: ID={}, Question ID={}", saved.getId(), request.getQuestionId());

        return toDto(saved);
    }

    @Override
    public List<MediaFileDto> getMediaFilesByQuestionId(Long questionId) {
        return mediaFileRepository.findByRelatedTableAndRelatedId("questions", String.valueOf(questionId))
                .stream()
                .map(this::toDto)
                .collect(Collectors.toList());
    }

    @Override
    public MediaFileDto getMediaFileById(Long id) {
        MediaFiles mediaFile = mediaFileRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Media file not found with id: " + id));
        return toDto(mediaFile);
    }

    @Override
    @org.springframework.cache.annotation.CacheEvict(value="allQuestionsOfExam",allEntries=true)
    @Transactional
    public void deleteMediaFile(Long id) {
        MediaFiles mediaFile = mediaFileRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Media file not found with id: " + id));

        if (!"questions".equals(mediaFile.getRelatedTable()))
            throw new IllegalArgumentException("Not a question media file");
        requireEditor(Long.parseLong(mediaFile.getRelatedId()));
        mediaFileRepository.deleteById(id);
        storage.deleteAfterCommit(mediaFile.getFileUrl());
        log.info("Media file metadata deleted: ID={}", id);
    }

    @Override
    @org.springframework.cache.annotation.CacheEvict(value="allQuestionsOfExam",allEntries=true)
    @Transactional
    public void deleteMediaFilesByQuestionId(Long questionId) {
        requireEditor(questionId);
        List<MediaFiles> mediaFiles = mediaFileRepository.findByRelatedTableAndRelatedId(
            "questions", String.valueOf(questionId));

        mediaFileRepository.deleteByRelatedTableAndRelatedId("questions", String.valueOf(questionId));
        mediaFiles.forEach(m -> storage.deleteAfterCommit(m.getFileUrl()));
        log.info("Media files metadata deleted for question: ID={}, count={}", questionId, mediaFiles.size());
    }

    private MediaFileDto toDto(MediaFiles mediaFile) {
        Long questionId = null;
        if ("questions".equals(mediaFile.getRelatedTable()) && mediaFile.getRelatedId() != null) {
            try {
                questionId = Long.parseLong(mediaFile.getRelatedId());
            } catch (NumberFormatException e) {
            }
        }

        return MediaFileDto.builder()
                .id(mediaFile.getId())
                .fileName(mediaFile.getFileName())
                .fileUrl(mediaFile.getFileUrl())
                .mimeType(mediaFile.getMimeType())
                .sizeBytes(mediaFile.getSizeBytes())
                .questionId(questionId)
                .description(mediaFile.getDescription())
                .createdAt(mediaFile.getCreatedAt())
                .build();
    }
}

