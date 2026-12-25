package com.example.qnuquiz.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.example.qnuquiz.repository.UserRepository;
import com.example.qnuquiz.security.SecurityUtils;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AvatarStorageService {
    private final UserRepository users;
    private final R2StorageService storage;

    @Transactional
    public String replaceAvatar(MultipartFile file) {
        var id = SecurityUtils.getCurrentUserId();
        if (id == null) throw new org.springframework.security.access.AccessDeniedException("Login required");
        var user = users.findById(id).orElseThrow(() -> new EntityNotFoundException("User not found"));
        String previous = user.getAvatarUrl();
        var upload = storage.upload(file,"avatars/"+id,true);
        user.setAvatarUrl(upload.ref());
        users.saveAndFlush(user);
        if (previous != null && previous.startsWith("r2://qnuquiz/avatars/"+id+"/"))
            storage.deleteAfterCommit(previous);
        return upload.ref();
    }
}
