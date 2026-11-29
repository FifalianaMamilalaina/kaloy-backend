package org.example.mozika.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.mozika.auth.JwtService;
import org.example.mozika.dto.RestResponse;
import org.example.mozika.models.Song;
import org.example.mozika.models.User;
import org.example.mozika.repositories.SongRepository;
import org.example.mozika.repositories.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;

@RestController
@RequestMapping("/downloads")
@Tag(name = "Secure Downloads", description = "Gestion sécurisée et contrôlée du téléchargement des titres musicaux selon les autorisations et droits d'accès")
public class SecureDownloadController {

    private static final Logger log = LoggerFactory.getLogger(SecureDownloadController.class);

    private final SongRepository songRepository;
    private final UserRepository userRepository;
    private final JwtService jwtService;

    @Value("${kaloy.uploads.dossier:${user.dir}/uploads}")
    private String uploadsDossier;

    public SecureDownloadController(SongRepository songRepository,
                                    UserRepository userRepository,
                                    JwtService jwtService) {
        this.songRepository = songRepository;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    /**
     * Vérifie les droits d'accès et sert le fichier musical en téléchargement sécurisé.
     */
    @GetMapping("/songs/{songId}")
    @Operation(summary = "Téléchargement protégé d'un morceau musical")
    public ResponseEntity<?> telechargerMorceau(
            @PathVariable Long songId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        // 1. Contrôle d'authentification utilisateur
        String username = null;
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            try {
                if (jwtService.isTokenValid(token)) {
                    username = jwtService.extractEmail(token);
                }
            } catch (Exception e) {
                log.warn("Jeton JWT invalide lors de la tentative de téléchargement : {}", e.getMessage());
            }
        }

        if (username == null || username.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(RestResponse.buildErrorResponse(
                            HttpStatus.UNAUTHORIZED,
                            "Authentification requise : vous devez être connecté pour télécharger ce titre.",
                            null
                    ));
        }

        Optional<User> userOpt = userRepository.findByEmail(username);
        if (userOpt.isEmpty()) {
            userOpt = userRepository.findByPhone(username);
        }

        // 2. Recherche du morceau
        Optional<Song> songOpt = songRepository.findById(songId);
        if (songOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(RestResponse.buildErrorResponse(HttpStatus.NOT_FOUND, "Morceau introuvable avec l'ID : " + songId, null));
        }

        Song song = songOpt.get();

        // 3. Vérification des autorisations et du drapeau isDownloadable
        if (song.getIsDownloadable() == null || !song.getIsDownloadable()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(RestResponse.buildErrorResponse(
                            HttpStatus.FORBIDDEN,
                            "Accès refusé : Le téléchargement direct de ce morceau n'est pas autorisé par l'artiste ou la plateforme.",
                            null
                    ));
        }

        // 4. Vérification de la disponibilité du fichier audio
        String audioUrl = song.getAudioUrl();
        if (audioUrl == null || audioUrl.isBlank()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(RestResponse.buildErrorResponse(HttpStatus.NOT_FOUND, "Aucun fichier audio n'est disponible pour ce titre.", null));
        }

        try {
            Resource resource = null;
            String filename = song.getTitle().replaceAll("[^a-zA-Z0-9àáâäãåçèéêëìíîïñòóôöõøùúûüýÿ_\\- ]", "").trim();
            if (filename.isEmpty()) filename = "titre_" + song.getId();
            String downloadFilename = filename + ".mp3";

            // Cas 1 : URL locale ou chemin dans le dossier des uploads
            if (!audioUrl.startsWith("http://") && !audioUrl.startsWith("https://")) {
                // Chemin relatif
                Path filePath = Paths.get(uploadsDossier).resolve(audioUrl.replaceFirst("^/uploads/", "")).normalize();
                File f = filePath.toFile();
                if (f.exists() && f.canRead()) {
                    resource = new FileSystemResource(f);
                }
            } else if (audioUrl.contains("/uploads/")) {
                // URL interne pointant vers /uploads/
                String relativeName = audioUrl.substring(audioUrl.indexOf("/uploads/") + 9);
                Path filePath = Paths.get(uploadsDossier).resolve(relativeName).normalize();
                File f = filePath.toFile();
                if (f.exists() && f.canRead()) {
                    resource = new FileSystemResource(f);
                }
            }

            // Cas 2 : URL externe ou non trouvée sur disque local
            if (resource == null) {
                try {
                    resource = new UrlResource(URI.create(audioUrl));
                    if (!resource.exists() || !resource.isReadable()) {
                        resource = null;
                    }
                } catch (Exception e) {
                    resource = null;
                }
            }

            // Si le fichier physique existe, on le sert en flux direct avec en-têtes d'attachement
            if (resource != null && resource.exists()) {
                log.info("Téléchargement autorisé du titre '{}' (ID {}) par l'utilisateur '{}'",
                        song.getTitle(), song.getId(), username);

                String encodedFilename = URLEncoder.encode(downloadFilename, StandardCharsets.UTF_8).replace("+", "%20");

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.parseMediaType("audio/mpeg"));
                headers.setContentDisposition(ContentDisposition.attachment()
                        .filename(downloadFilename, StandardCharsets.UTF_8)
                        .build());
                headers.add(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION);

                return ResponseEntity.ok()
                        .headers(headers)
                        .body(resource);
            } else {
                // Redirection directe vers l'URL si ressource distante
                log.info("Redirection de téléchargement pour '{}' vers l'URL externe", song.getTitle());
                return ResponseEntity.status(HttpStatus.FOUND)
                        .location(URI.create(audioUrl))
                        .build();
            }

        } catch (Exception e) {
            log.error("Erreur lors de la préparation du téléchargement du morceau {} : {}", songId, e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(RestResponse.buildErrorResponse(
                            HttpStatus.INTERNAL_SERVER_ERROR,
                            "Erreur serveur lors de la préparation du téléchargement : " + e.getMessage(),
                            null
                    ));
        }
    }
}

