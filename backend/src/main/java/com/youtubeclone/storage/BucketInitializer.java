package com.youtubeclone.storage;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Profile("!test & !worker")
public class BucketInitializer {

    private final ObjectStorageService objectStorageService;

    public BucketInitializer(ObjectStorageService objectStorageService) {
        this.objectStorageService = objectStorageService;
    }

    @EventListener(ApplicationReadyEvent.class)
    void onReady() {
        objectStorageService.ensureBucketExists();
    }
}