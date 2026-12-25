package com.example.qnuquiz.controller;

import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.example.qnuquiz.service.AvatarStorageService;
import com.example.qnuquiz.service.R2StorageService;
import com.example.qnuquiz.service.MediaReadAccessService;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/storage")
@RequiredArgsConstructor
public class StorageController {
    private final R2StorageService storage;
    private final AvatarStorageService avatars;
    private final MediaReadAccessService access;

    @PostMapping(value="/avatar", consumes="multipart/form-data")
    @PreAuthorize("hasAnyRole('ADMIN','TEACHER','STUDENT')")
    public Map<String,String> uploadAvatar(@RequestParam("file") MultipartFile file) {
        return Map.of("avatarUrl", avatars.replaceAvatar(file));
    }

    @GetMapping("/url")
    @PreAuthorize("hasAnyRole('ADMIN','TEACHER','STUDENT')")
    public ResponseEntity<Map<String,String>> url(@RequestParam String ref) {
        access.requireRead(ref);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("url",storage.signedReadUrl(ref)));
    }
}
