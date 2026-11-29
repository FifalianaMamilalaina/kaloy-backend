package org.example.mozika.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.mozika.dto.RestResponse;
import org.example.mozika.models.*;
import org.example.mozika.repositories.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/editorial-pitches")
@Tag(name = "Editorial Pitches", description = "Soumissions de morceaux aux playlists éditoriales Mozika")
public class EditorialPitchController {

    private final EditorialPitchRepository pitchRepository;
    private final ArtistRepository artistRepository;
    private final SongRepository songRepository;
    private final EditorialPlaylistRepository playlistRepository;

    public EditorialPitchController(
            EditorialPitchRepository pitchRepository,
            ArtistRepository artistRepository,
            SongRepository songRepository,
            EditorialPlaylistRepository playlistRepository) {
        this.pitchRepository = pitchRepository;
        this.artistRepository = artistRepository;
        this.songRepository = songRepository;
        this.playlistRepository = playlistRepository;
    }

    public static class PitchRequest {
        public Long artistId;
        public Long songId;
        public Long editorialPlaylistId;
        public String pitchNote;
    }

    @Operation(summary = "Soumettre un morceau à une playlist éditoriale")
    @PostMapping
    public ResponseEntity<?> soumettre(@RequestBody PitchRequest req) {
        if (req.artistId == null || req.songId == null) {
            return ResponseEntity.badRequest().body(
                RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST, "artistId et songId sont requis", null));
        }

        Optional<Artist> artistOpt = artistRepository.findById(req.artistId);
        if (artistOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                RestResponse.buildErrorResponse(HttpStatus.NOT_FOUND, "Artiste introuvable", null));
        }

        Optional<Song> songOpt = songRepository.findById(req.songId);
        if (songOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                RestResponse.buildErrorResponse(HttpStatus.NOT_FOUND, "Morceau introuvable", null));
        }

        Artist artist = artistOpt.get();
        Song song = songOpt.get();

        // Vérifier que le morceau appartient bien à l'artiste
        if (!song.getArtistidArtists().getId().equals(artist.getId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
                RestResponse.buildErrorResponse(HttpStatus.FORBIDDEN, "Ce morceau n'appartient pas à cet artiste", null));
        }

        // Vérifier qu'une soumission identique n'existe pas déjà en PENDING
        List<EditorialPitch> existing = pitchRepository.findBySong(song);
        boolean alreadyPending = existing.stream().anyMatch(p -> "PENDING".equals(p.getStatus()));
        if (alreadyPending) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                RestResponse.buildErrorResponse(HttpStatus.CONFLICT,
                    "Une soumission est déjà en attente pour ce morceau", null));
        }

        EditorialPitch pitch = new EditorialPitch();
        pitch.setSong(song);
        pitch.setArtist(artist);
        pitch.setPitchNote(req.pitchNote);
        pitch.setStatus("PENDING");
        pitch.setSubmittedAt(LocalDateTime.now());

        if (req.editorialPlaylistId != null) {
            playlistRepository.findById(req.editorialPlaylistId).ifPresent(pitch::setEditorialPlaylist);
        }

        EditorialPitch saved = pitchRepository.save(pitch);

        return ResponseEntity.status(HttpStatus.CREATED).body(
            RestResponse.buildSuccessResponse(HttpStatus.CREATED,
                "Votre morceau a été soumis aux curateurs Mozika avec succès !", saved));
    }

    @Operation(summary = "Lister les soumissions d'un artiste")
    @GetMapping("/artist/{artistId}")
    public ResponseEntity<?> parArtiste(@PathVariable Long artistId) {
        Optional<Artist> artistOpt = artistRepository.findById(artistId);
        if (artistOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                RestResponse.buildErrorResponse(HttpStatus.NOT_FOUND, "Artiste introuvable", null));
        }

        List<EditorialPitch> pitches = pitchRepository.findByArtistOrderBySubmittedAtDesc(artistOpt.get());
        return ResponseEntity.ok(RestResponse.buildSuccessResponse(HttpStatus.OK,
            pitches.isEmpty() ? "Aucune soumission pour cet artiste" : "Soumissions récupérées",
            pitches));
    }

    @Operation(summary = "Lister toutes les soumissions (côté admin/curateur)")
    @GetMapping
    public ResponseEntity<?> tousLesPitches(@RequestParam(defaultValue = "PENDING") String status) {
        List<EditorialPitch> pitches = pitchRepository.findByStatusOrderBySubmittedAtDesc(status);
        return ResponseEntity.ok(RestResponse.buildSuccessResponse(HttpStatus.OK,
            "Soumissions récupérées : " + pitches.size() + " résultat(s)", pitches));
    }

    @Operation(summary = "Mettre à jour le statut d'une soumission (curateur)")
    @PutMapping("/{id}")
    public ResponseEntity<?> reviser(@PathVariable Long id,
                                     @RequestParam String status,
                                     @RequestParam(required = false) String feedback) {
        Optional<EditorialPitch> pitchOpt = pitchRepository.findById(id);
        if (pitchOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                RestResponse.buildErrorResponse(HttpStatus.NOT_FOUND, "Soumission introuvable", null));
        }

        EditorialPitch pitch = pitchOpt.get();
        if (!List.of("PENDING", "ACCEPTED", "REJECTED").contains(status.toUpperCase())) {
            return ResponseEntity.badRequest().body(
                RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST,
                    "Statut invalide. Valeurs acceptées : PENDING, ACCEPTED, REJECTED", null));
        }

        pitch.setStatus(status.toUpperCase());
        pitch.setCuratorFeedback(feedback);
        pitch.setReviewedAt(LocalDateTime.now());
        EditorialPitch updated = pitchRepository.save(pitch);

        return ResponseEntity.ok(RestResponse.buildSuccessResponse(HttpStatus.OK,
            "Soumission mise à jour avec statut : " + status, updated));
    }
}

