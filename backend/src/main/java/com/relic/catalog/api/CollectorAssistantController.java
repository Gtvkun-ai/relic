package com.relic.catalog.api;

import com.relic.catalog.application.CollectorAssistant;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Endpoint chỉ dành cho người đã đăng nhập (SecurityConfig anyRequest().authenticated()). */
@RestController
@RequestMapping("/api/v1/assistant")
public class CollectorAssistantController {
    private final CollectorAssistant assistant;
    public CollectorAssistantController(CollectorAssistant assistant) { this.assistant=assistant; }
    @PostMapping("/recommend")
    public ResponseEntity<CollectorAssistant.Result> recommend(@RequestBody CollectorAssistant.Request request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(assistant.recommend(request));
    }
}
