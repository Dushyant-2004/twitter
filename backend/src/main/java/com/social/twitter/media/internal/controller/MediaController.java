package com.social.twitter.media.internal.controller;

import com.social.twitter.media.MediaService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/media")
@Slf4j
public class MediaController {

    @Autowired
    private MediaService mediaService;

    @PostMapping("/uploadMedia")
    public String uploadMedia(@RequestParam("media") MultipartFile multipartFile) throws IOException {
        if (multipartFile.isEmpty()){
            throw new RuntimeException("Media is empty.");
        }
        else {
            try {
                String imageUrl = mediaService.uploadFile(multipartFile);
                log.debug("Uploaded media: {}", imageUrl);
                return imageUrl;
            }
            catch (Exception e){
                log.error("Failed to upload media", e);
            }
        }
        return null;
    }

    @PostMapping("/deleteMedia")
    public String deleteMedia(@RequestParam String imageUrl){
        try {
            mediaService.deleteFile(imageUrl);
            return "success";
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }



}
