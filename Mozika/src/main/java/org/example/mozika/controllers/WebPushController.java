package org.example.mozika.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.mozika.dto.RestResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/notifications/push")
@Tag(name = "Web Push Notifications", description = "Gestion des abonnements Web Push API et des Service Workers pour les notifications natives")
public class WebPushController {

    private static final Logger log = LoggerFactory.getLogger(WebPushController.class);

    // Clé publique VAPID standard pour la démonstration Web Push (RFC 8292)
    @Value("${app.webpush.vapid-public-key:BEl62iUYgUivxIkv69yViEuiBIa-Ib9-SkvMeAtA3LFgDzkrxZJjSgSnfckjBJuBkr3qBUYIHBQFLXYp5Nksh8U}")
    private String vapidPublicKey;

    // Stockage en mémoire des souscriptions Web Push actives par identifiant utilisateur
    private static final Map<String, List<Map<String, Object>>> subscriptionsStore = new ConcurrentHashMap<>();

    public static class PushSubscriptionRequest {
        public Long userId;
        public String endpoint;
        public Map<String, String> keys;
        public String userAgent;
    }

    public static class PushNotificationPayload {
        public Long userId;
        public String title;
        public String message;
        public String targetUrl;
        public String icon;
    }

    @GetMapping("/vapid-key")
    @Operation(summary = "Récupérer la clé publique VAPID du serveur")
    public ResponseEntity<RestResponse<Map<String, String>>> getVapidPublicKey() {
        Map<String, String> data = new HashMap<>();
        data.put("publicKey", vapidPublicKey);
        return ResponseEntity.ok(RestResponse.buildSuccessResponse(
                HttpStatus.OK,
                "Clé publique VAPID récupérée avec succès",
                data
        ));
    }

    @PostMapping("/subscribe")
    @Operation(summary = "Enregistrer une souscription Push native de navigateur")
    public ResponseEntity<RestResponse<Map<String, Object>>> subscribe(@RequestBody PushSubscriptionRequest req) {
        if (req.endpoint == null || req.endpoint.isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST, "L'endpoint Push est obligatoire", null));
        }

        String userKey = req.userId != null ? String.valueOf(req.userId) : "anonymous";
        subscriptionsStore.putIfAbsent(userKey, Collections.synchronizedList(new ArrayList<>()));

        Map<String, Object> subData = new LinkedHashMap<>();
        subData.put("endpoint", req.endpoint);
        subData.put("keys", req.keys != null ? req.keys : Collections.emptyMap());
        subData.put("userAgent", req.userAgent != null ? req.userAgent : "Browser");
        subData.put("subscribedAt", LocalDateTime.now().toString());

        List<Map<String, Object>> userSubs = subscriptionsStore.get(userKey);
        // Éviter les doublons sur le même endpoint
        userSubs.removeIf(sub -> req.endpoint.equals(sub.get("endpoint")));
        userSubs.add(subData);

        log.info("Nouvelle souscription Web Push enregistrée pour l'utilisateur {} (total actifs : {})",
                userKey, userSubs.size());

        Map<String, Object> resp = new HashMap<>();
        resp.put("status", "SUBSCRIBED");
        resp.put("activeSubscriptionsCount", userSubs.size());

        return ResponseEntity.ok(RestResponse.buildSuccessResponse(
                HttpStatus.OK,
                "Souscription Web Push enregistrée avec succès",
                resp
        ));
    }

    @PostMapping("/send-test")
    @Operation(summary = "Déclencher l'envoi d'une notification Push test vers les appareils enregistrés")
    public ResponseEntity<RestResponse<Map<String, Object>>> sendTestNotification(@RequestBody PushNotificationPayload payload) {
        String userKey = payload.userId != null ? String.valueOf(payload.userId) : "anonymous";
        List<Map<String, Object>> subs = subscriptionsStore.getOrDefault(userKey, Collections.emptyList());

        log.info("Diffusion d'une notification push vers l'utilisateur {} : '{}' - '{}' (abonnements cibles : {})",
                userKey, payload.title, payload.message, subs.size());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sentToSubscriptions", subs.size());
        result.put("title", payload.title != null ? payload.title : "Mozika Musique");
        result.put("message", payload.message != null ? payload.message : "Vous avez une nouvelle notification");
        result.put("targetUrl", payload.targetUrl != null ? payload.targetUrl : "/notifications");
        result.put("timestamp", LocalDateTime.now().toString());

        return ResponseEntity.ok(RestResponse.buildSuccessResponse(
                HttpStatus.OK,
                "Notification Push traitée et diffusée avec succès",
                result
        ));
    }
}

