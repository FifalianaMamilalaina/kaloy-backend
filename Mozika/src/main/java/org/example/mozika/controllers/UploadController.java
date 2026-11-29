package org.example.mozika.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.mozika.dto.RestResponse;
import org.example.mozika.models.Artist;
import org.example.mozika.models.ContentSubmission;
import org.example.mozika.models.Song;
import org.example.mozika.repositories.ArtistRepository;
import org.example.mozika.repositories.AudioStorageTypeRepository;
import org.example.mozika.repositories.ContentSubmissionRepository;
import org.example.mozika.repositories.SongRepository;
import org.example.mozika.repositories.SubmissionStatuseRepository;
import org.example.mozika.repositories.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Reception des fichiers envoyes par l'application (photos d'evenement, archives pipeline).
 *
 * Les fichiers sont ecrits sur le disque du serveur, dans le dossier
 * kaloy.uploads.dossier, et relus via GET /uploads/{nom} (voir WebConfig).
 * On renvoie une URL absolue : l'application la stocke telle quelle dans
 * event_media.url, qui attend une adresse deja hebergee.
 */
@RestController
@RequestMapping("/uploads")
@Tag(name = "Uploads", description = "Envoi de fichiers (photos d'evenement, archives pipeline)")
public class UploadController {

    @Value("${kaloy.uploads.dossier}")
    private String dossier;

    @Value("${kaloy.uploads.url-publique}")
    private String urlPublique;

    private final ContentSubmissionRepository contentSubmissionRepository;
    private final SubmissionStatuseRepository submissionStatuseRepository;
    private final ArtistRepository artistRepository;
    private final UserRepository userRepository;
    private final SongRepository songRepository;
    private final AudioStorageTypeRepository audioStorageTypeRepository;

    public UploadController(ContentSubmissionRepository contentSubmissionRepository,
                            SubmissionStatuseRepository submissionStatuseRepository,
                            ArtistRepository artistRepository,
                            UserRepository userRepository,
                            SongRepository songRepository,
                            AudioStorageTypeRepository audioStorageTypeRepository) {
        this.contentSubmissionRepository = contentSubmissionRepository;
        this.submissionStatuseRepository = submissionStatuseRepository;
        this.artistRepository = artistRepository;
        this.userRepository = userRepository;
        this.songRepository = songRepository;
        this.audioStorageTypeRepository = audioStorageTypeRepository;
    }

    /**
     * Une seule extension par type accepte. Images pour les pochettes et la
     * galerie ; audio, video et PDF pour le pipeline d'ingestion (Sprint 8-9).
     */
    private static final Map<String, String> EXTENSIONS_AUTORISEES = Map.ofEntries(
            Map.entry("image/jpeg", ".jpg"),
            Map.entry("image/jpg", ".jpg"),
            Map.entry("image/png", ".png"),
            Map.entry("image/webp", ".webp"),
            Map.entry("image/gif", ".gif"),
            Map.entry("audio/mpeg", ".mp3"),
            Map.entry("audio/mp3", ".mp3"),
            Map.entry("video/mp4", ".mp4"),
            Map.entry("application/pdf", ".pdf")
    );

    /** 200 Mo : un MP3 d'album ou un clip MP4 depassent largement 25 Mo. */
    private static final long TAILLE_MAX = 200L * 1024L * 1024L;

    @Operation(
            summary = "Envoyer un fichier",
            description = "Recoit une image et renvoie l'URL publique permettant de la relire."
    )
    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<?> televerser(@RequestParam("fichier") MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            return ResponseEntity.badRequest().body(
                    RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST, "Fichier vide", null));
        }
        if (fichier.getSize() > TAILLE_MAX) {
            return ResponseEntity.badRequest().body(
                    RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST,
                            "Fichier trop volumineux (200 Mo maximum)", null));
        }

        String typeMime = fichier.getContentType() == null
                ? "" : fichier.getContentType().toLowerCase(Locale.ROOT);
        String extension = EXTENSIONS_AUTORISEES.get(typeMime);
        if (extension == null) {
            return ResponseEntity.badRequest().body(
                    RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST,
                            "Format non supporte : " + typeMime + " (JPEG, PNG, WebP, MP3, MP4 ou PDF attendus)", null));
        }

        try {
            Path racine = Paths.get(dossier).toAbsolutePath().normalize();
            Files.createDirectories(racine);

            String nom = UUID.randomUUID().toString().replace("-", "") + extension;
            Path destination = racine.resolve(nom);

            try (var flux = fichier.getInputStream()) {
                Files.copy(flux, destination, StandardCopyOption.REPLACE_EXISTING);
            }

            String url = urlPublique.endsWith("/") ? urlPublique + nom : urlPublique + "/" + nom;
            return ResponseEntity.status(HttpStatus.CREATED).body(
                    RestResponse.buildSuccessResponse(HttpStatus.CREATED,
                            "fichier televerse avec succes", url));
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    RestResponse.buildErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR,
                            "Echec de l'ecriture du fichier : " + e.getMessage(), null));
        }
    }

    @Operation(
            summary = "Envoyer une archive musicale vers le pipeline",
            description = "Reçoit une archive .zip, extrait les fichiers (mp3, solfa, paroles), enregistre les liens YouTube et crée/met à jour la chanson."
    )
    @PostMapping(value = "/archive", consumes = "multipart/form-data")
    public ResponseEntity<?> televerserArchive(
            @RequestParam("fichier") MultipartFile fichier,
            @RequestParam(value = "artiste", required = false) String artiste,
            @RequestParam(value = "titre", required = false) String titre,
            @RequestParam(value = "nomArchive", required = false) String nomArchive,
            @RequestParam(value = "karaokeYoutubeUrl", required = false) String karaokeYoutubeUrl,
            @RequestParam(value = "videoYoutubeUrl", required = false) String videoYoutubeUrl,
            @RequestParam(value = "karaokeVideo", required = false) MultipartFile karaokeVideo,
            @AuthenticationPrincipal UserDetails userDetails) {

        if (fichier == null || fichier.isEmpty()) {
            return ResponseEntity.badRequest().body(
                    RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST, "Fichier vide", null));
        }
        if (fichier.getSize() > TAILLE_MAX) {
            return ResponseEntity.badRequest().body(
                    RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST,
                            "Fichier trop volumineux (200 Mo maximum)", null));
        }

        String nomOriginal = fichier.getOriginalFilename() != null ? fichier.getOriginalFilename() : "archive.zip";
        String finalName = (nomArchive != null && !nomArchive.isBlank()) ? nomArchive.trim() : nomOriginal;
        if (!finalName.toLowerCase().endsWith(".zip")) {
            finalName += ".zip";
        }

        try {
            Path racine = Paths.get(dossier).toAbsolutePath().normalize();
            Files.createDirectories(racine);

            // 1. Sauvegarde brute du fichier zip
            Path destination = racine.resolve(finalName);
            try (var flux = fichier.getInputStream()) {
                Files.copy(flux, destination, StandardCopyOption.REPLACE_EXISTING);
            }

            String prefix = finalName.replaceAll("(?i)\\.zip$", "");

            // 1b. Traitement direct du fichier vidéo karaoké importé
            String extractedKaraokeUrl = null;
            if (karaokeVideo != null && !karaokeVideo.isEmpty()) {
                String kOrig = karaokeVideo.getOriginalFilename() != null ? karaokeVideo.getOriginalFilename() : "karaoke.mp4";
                String kExt = kOrig.lastIndexOf(".") > 0 ? kOrig.substring(kOrig.lastIndexOf(".")) : ".mp4";
                String outKaraokeName = prefix + "_karaoke" + kExt;
                Path destKaraoke = racine.resolve(outKaraokeName);
                try (var flux = karaokeVideo.getInputStream()) {
                    Files.copy(flux, destKaraoke, StandardCopyOption.REPLACE_EXISTING);
                }
                extractedKaraokeUrl = urlPublique.endsWith("/") ? urlPublique + outKaraokeName : urlPublique + "/" + outKaraokeName;
            }

            // 2. Décompression automatique et extraction des composants : mp3, solfa, paroles
            String extractedAudioUrl = null;
            String extractedSolfaUrl = null;
            String extractedLyrics = null;
            String extractedVideoUrl = null;

            try (ZipInputStream zis = new ZipInputStream(fichier.getInputStream())) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (entry.isDirectory()) {
                        zis.closeEntry();
                        continue;
                    }
                    String entryName = entry.getName();
                    if (entryName.startsWith("__MACOSX") || entryName.contains("/.") || entryName.startsWith(".")) {
                        zis.closeEntry();
                        continue;
                    }
                    // Extraire uniquement le nom du fichier (ignore le chemin de dossier dans le zip)
                    String simpleName = Paths.get(entryName.replace('\\', '/')).getFileName().toString();
                    String lowerName = simpleName.toLowerCase(Locale.ROOT);
                    byte[] content = zis.readAllBytes();
                    zis.closeEntry();

                    if (lowerName.endsWith(".mp3") || lowerName.endsWith(".m4a") || lowerName.endsWith(".wav")) {
                        String ext = lowerName.endsWith(".m4a") ? ".m4a" : (lowerName.endsWith(".wav") ? ".wav" : ".mp3");
                        String outAudioName = prefix + "_audio" + ext;
                        Files.write(racine.resolve(outAudioName), content);
                        extractedAudioUrl = urlPublique.endsWith("/") ? urlPublique + outAudioName : urlPublique + "/" + outAudioName;
                    } else if (lowerName.endsWith(".pdf") || lowerName.contains("solfa") || lowerName.contains("partition")) {
                        String ext = lowerName.endsWith(".pdf") ? ".pdf" : (lowerName.endsWith(".txt") ? ".txt" : ".pdf");
                        String outSolfaName = prefix + "_solfa" + ext;
                        Files.write(racine.resolve(outSolfaName), content);
                        extractedSolfaUrl = urlPublique.endsWith("/") ? urlPublique + outSolfaName : urlPublique + "/" + outSolfaName;
                    } else if (lowerName.contains("parole") || lowerName.contains("lyric") || lowerName.endsWith(".txt") || lowerName.endsWith(".lrc")) {
                        try {
                            extractedLyrics = new String(content, StandardCharsets.UTF_8).trim();
                        } catch (Exception ex) {
                            extractedLyrics = new String(content).trim();
                        }
                    } else if (lowerName.endsWith(".mp4") || lowerName.endsWith(".webm")) {
                        if (lowerName.contains("karaoke") || lowerName.contains("karaoké")) {
                            String ext = lowerName.endsWith(".webm") ? ".webm" : ".mp4";
                            String outVidName = prefix + "_karaoke" + ext;
                            Files.write(racine.resolve(outVidName), content);
                            extractedKaraokeUrl = urlPublique.endsWith("/") ? urlPublique + outVidName : urlPublique + "/" + outVidName;
                        } else {
                            String ext = lowerName.endsWith(".webm") ? ".webm" : ".mp4";
                            String outVidName = prefix + "_video" + ext;
                            Files.write(racine.resolve(outVidName), content);
                            extractedVideoUrl = urlPublique.endsWith("/") ? urlPublique + outVidName : urlPublique + "/" + outVidName;
                        }
                    }
                }
            }

            // --- Validation de l'archive ---
            // 1. Le fichier MP3 (ou audio) est OBLIGATOIRE
            if (extractedAudioUrl == null || extractedAudioUrl.isBlank()) {
                Files.deleteIfExists(destination);
                return ResponseEntity.badRequest().body(
                        RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST,
                                "Archive invalide : le fichier audio MP3 est obligatoire mais n'a pas été trouvé dans l'archive .zip.", null));
            }

            // 2. Au moins un des deux fichiers est obligatoire : solfa OU paroles
            boolean hasSolfa = extractedSolfaUrl != null && !extractedSolfaUrl.isBlank();
            boolean hasLyrics = extractedLyrics != null && !extractedLyrics.isBlank();
            if (!hasSolfa && !hasLyrics) {
                Files.deleteIfExists(destination);
                return ResponseEntity.badRequest().body(
                        RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST,
                                "Archive invalide : l'archive doit contenir au moins un des deux fichiers suivants : la partition solfa (PDF) ou les paroles (texte).", null));
            }

            // 3. Identification de l'artiste
            Artist artist = null;
            if (userDetails != null && userDetails.getUsername() != null) {
                var userOpt = userRepository.findByEmail(userDetails.getUsername());
                if (userOpt.isPresent()) {
                    var artists = artistRepository.findByUseridUsers(userOpt.get());
                    if (!artists.isEmpty()) {
                        artist = artists.get(0);
                    }
                }
            }

            // Fallback par nom d'artiste passé en paramètre
            if (artiste != null && !artiste.isBlank()) {
                String cleanArtist = artiste.trim();
                for (Artist a : artistRepository.findAll()) {
                    if (cleanArtist.equalsIgnoreCase(a.getStageName())) {
                        artist = a;
                        break;
                    }
                }
            }

            // Fallback ultime : premier artiste existant en base
            if (artist == null) {
                var allArtists = artistRepository.findAll();
                if (!allArtists.isEmpty()) {
                    artist = allArtists.get(0);
                }
            }

            // 4. Résolution du titre de la chanson
            String resolvedTitle = (titre != null && !titre.isBlank()) ? titre.trim() : null;
            if (resolvedTitle == null) {
                if (prefix.contains("_")) {
                    String[] parts = prefix.split("_");
                    resolvedTitle = parts[parts.length - 1].trim();
                } else {
                    resolvedTitle = prefix.trim();
                }
            }

            // 5. Création ou mise à jour de l'entité Song
            Song song = null;
            if (artist != null) {
                for (Song s : songRepository.findByArtistidArtists(artist)) {
                    if (s.getTitle() != null && s.getTitle().equalsIgnoreCase(resolvedTitle)) {
                        song = s;
                        break;
                    }
                }
            }

            if (song == null) {
                song = new Song();
                song.setTitle(resolvedTitle);
                song.setArtistidArtists(artist);
                song.setLanguage("mg");
                song.setIsDownloadable(true);
                song.setCreatedAt(LocalDateTime.now());
                audioStorageTypeRepository.findById(1L).ifPresent(song::setStoragetypeidAudioStorageTypes);
            }
            // La chanson est créée mais NON publiée : elle attend la validation admin
            song.setIsPublished(false);

            song.setAudioUrl(extractedAudioUrl);

            // Vidéo YouTube ou vidéo extraite
            if (videoYoutubeUrl != null && !videoYoutubeUrl.isBlank()) {
                song.setVideoUrl(videoYoutubeUrl.trim());
            } else if (extractedVideoUrl != null && song.getVideoUrl() == null) {
                song.setVideoUrl(extractedVideoUrl);
            }

            // Karaoké : vidéo de karaoké importée ou extraite, ou lien YouTube
            if (extractedKaraokeUrl != null) {
                song.setKaraokeAudioUrl(extractedKaraokeUrl);
            } else if (karaokeYoutubeUrl != null && !karaokeYoutubeUrl.isBlank()) {
                song.setKaraokeAudioUrl(karaokeYoutubeUrl.trim());
            }

            if (extractedSolfaUrl != null) {
                song.setSolfaUrl(extractedSolfaUrl);
            }

            if (extractedLyrics != null && !extractedLyrics.isBlank()) {
                song.setLyrics(extractedLyrics);
            }

            Song savedSong = songRepository.save(song);

            // 6. Enregistrement de la soumission de contenu (statut PENDING = 1)
            ContentSubmission submission = new ContentSubmission();
            submission.setSourceFilename(finalName);
            submission.setFileType("zip");
            submission.setSubmittedAt(LocalDateTime.now());
            submission.setArtistidArtists(artist);
            submission.setSongId(savedSong.getId()); // lien vers la chanson à valider
            submissionStatuseRepository.findById(1L).ifPresent(submission::setStatusidSubmissionStatuses);

            ContentSubmission saved = contentSubmissionRepository.save(submission);

            Map<String, Object> data = new HashMap<>();
            data.put("id", saved.getId());
            data.put("songId", savedSong.getId());
            data.put("titre", savedSong.getTitle());
            data.put("nomArchive", finalName);
            data.put("taille", fichier.getSize());
            data.put("statut", "PENDING");
            data.put("artiste", artist != null ? artist.getStageName() : "");
            data.put("audioUrl", savedSong.getAudioUrl());
            data.put("solfaUrl", savedSong.getSolfaUrl());
            data.put("videoUrl", savedSong.getVideoUrl());
            data.put("karaokeYoutubeUrl", savedSong.getKaraokeAudioUrl());
            data.put("hasLyrics", savedSong.getLyrics() != null && !savedSong.getLyrics().isBlank());

            return ResponseEntity.status(HttpStatus.CREATED).body(
                    RestResponse.buildSuccessResponse(HttpStatus.CREATED,
                            "Archive " + finalName + " traitée avec succès ! Audio, solfa, paroles et liens YouTube enregistrés.", data));

        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    RestResponse.buildErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR,
                            "Échec du traitement de l'archive : " + e.getMessage(), null));
        }
    }
}
