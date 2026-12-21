package com.social.twitter.media.internal.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.social.twitter.media.MediaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class MediaServiceImpl implements MediaService {

    private final Cloudinary cloudinary;


    @Override
    public String uploadFile(MultipartFile multipartFile) throws IOException {
        String contentType = multipartFile.getContentType();
        log.debug("Uploading file with content type: {}", contentType);

        String resourceType = "auto"; // Let Cloudinary decide, works for both images and videos

        Map uploadResult = cloudinary.uploader().upload(
                multipartFile.getBytes(),
                Map.of(
                        "public_id", UUID.randomUUID().toString(),
                        "resource_type", resourceType
                )
        );

        return uploadResult.get("url").toString();
    }

    public String extractPublicId(String imageUrl) {
        // Remove base URL and version
        int uploadIndex = imageUrl.indexOf("/upload/");
        if (uploadIndex == -1) return null;

        String afterUpload = imageUrl.substring(uploadIndex + "/upload/".length());
        // Remove versioning
        String[] parts = afterUpload.split("/");
        if (parts.length < 2) return null;

        String versionOrFolder = parts[0];
        if (versionOrFolder.matches("v\\d+")) {
            afterUpload = afterUpload.substring(versionOrFolder.length() + 1);
        }

        // Remove file extension
        int dotIndex = afterUpload.lastIndexOf('.');
        return (dotIndex > -1) ? afterUpload.substring(0, dotIndex) : afterUpload;
    }

    @Override
    public void deleteFile(String url) throws IOException {
        String publicID = extractPublicId(url);
        Map result = cloudinary.uploader().destroy(publicID, ObjectUtils.emptyMap());
        log.debug("Cloudinary delete result: {}", result);
    }
}
