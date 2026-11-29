package org.example.mozika.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.example.mozika.dto.RestResponse;
import org.example.mozika.models.Artist;
import org.example.mozika.models.Song;
import org.example.mozika.repositories.ArtistRepository;
import org.example.mozika.repositories.SongRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/stats/artist")
@Tag(name = "Artist Statistics", description = "Calcul optimisé côté serveur des statistiques d'écoute et d'engagement pour les artistes")
public class ArtistStatsController {

    private final ArtistRepository artistRepository;
    private final SongRepository songRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public ArtistStatsController(ArtistRepository artistRepository, SongRepository songRepository) {
        this.artistRepository = artistRepository;
        this.songRepository = songRepository;
    }

    @GetMapping("/{artistId}")
    @Operation(summary = "Statistiques agrégées côté serveur pour le tableau de bord artiste")
    public ResponseEntity<RestResponse<Map<String, Object>>> getArtistStats(
            @PathVariable Long artistId,
            @RequestParam(defaultValue = "30") int days) {

        Optional<Artist> artistOpt = artistRepository.findById(artistId);
        if (artistOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(RestResponse.buildErrorResponse(HttpStatus.NOT_FOUND, "Artiste introuvable avec l'ID: " + artistId, null));
        }

        Artist artist = artistOpt.get();
        List<Song> songs = songRepository.findByArtistidArtists(artist);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("artistId", artistId);
        result.put("stageName", artist.getStageName());
        result.put("periodDays", days);
        result.put("totalSongs", songs.size());

        if (songs.isEmpty()) {
            result.put("totalPlays", 0L);
            result.put("periodPlays", 0L);
            result.put("totalLikes", 0L);
            result.put("totalComments", 0L);
            result.put("dailyPlays", Collections.emptyList());
            result.put("topPlayed", Collections.emptyList());
            result.put("topLiked", Collections.emptyList());
            result.put("topCommented", Collections.emptyList());
            result.put("demographics", buildDemographicsPayload());

            return ResponseEntity.ok(RestResponse.buildSuccessResponse(
                    HttpStatus.OK,
                    "Statistiques calculées avec succès côté serveur",
                    result
            ));
        }

        List<Long> songIds = songs.stream().map(Song::getId).toList();
        Map<Long, Song> songMap = songs.stream().collect(Collectors.toMap(Song::getId, s -> s));

        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);

        // 1. Total écoutes (all time)
        Long totalPlays = ((Number) entityManager.createQuery(
                "SELECT count(lh) FROM ListeningHistory lh WHERE lh.songidSongs.id IN :songIds")
                .setParameter("songIds", songIds)
                .getSingleResult()).longValue();
        result.put("totalPlays", totalPlays);

        // 2. Écoutes sur la période demandée
        Long periodPlays = ((Number) entityManager.createQuery(
                "SELECT count(lh) FROM ListeningHistory lh WHERE lh.songidSongs.id IN :songIds AND lh.listenedAt >= :cutoff")
                .setParameter("songIds", songIds)
                .setParameter("cutoff", cutoff)
                .getSingleResult()).longValue();
        result.put("periodPlays", periodPlays);

        // 3. Total likes (targetTypeId = 4 pour Song)
        Long totalLikes = ((Number) entityManager.createQuery(
                "SELECT count(l) FROM Like l WHERE l.targettypeidInteractionTargets.id = 4 AND l.targetId IN :songIds")
                .setParameter("songIds", songIds)
                .getSingleResult()).longValue();
        result.put("totalLikes", totalLikes);

        // 4. Total commentaires
        Long totalComments = ((Number) entityManager.createQuery(
                "SELECT count(c) FROM Comment c WHERE c.targettypeidInteractionTargets.id = 4 AND c.targetId IN :songIds")
                .setParameter("songIds", songIds)
                .getSingleResult()).longValue();
        result.put("totalComments", totalComments);

        // 5. Évolution journalière sur les X derniers jours
        List<Object[]> rawDaily = entityManager.createNativeQuery(
                "SELECT cast(lh.listened_at as date) as play_date, count(*) as count " +
                "FROM listening_history lh " +
                "WHERE lh.song_id IN (:songIds) AND lh.listened_at >= :cutoff " +
                "GROUP BY cast(lh.listened_at as date) " +
                "ORDER BY play_date ASC")
                .setParameter("songIds", songIds)
                .setParameter("cutoff", cutoff)
                .getResultList();

        Map<String, Long> dateCountMap = new HashMap<>();
        for (Object[] row : rawDaily) {
            String dateStr = String.valueOf(row[0]);
            Long c = ((Number) row[1]).longValue();
            dateCountMap.put(dateStr, c);
        }

        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM");
        DateTimeFormatter keyDtf = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> dailyList = new ArrayList<>();

        for (int i = days - 1; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            String fullKey = d.format(keyDtf);
            String label = d.format(dtf);
            Long count = dateCountMap.getOrDefault(fullKey, 0L);

            Map<String, Object> dayPt = new LinkedHashMap<>();
            dayPt.put("date", fullKey);
            dayPt.put("label", label);
            dayPt.put("value", count);
            dailyList.add(dayPt);
        }
        result.put("dailyPlays", dailyList);

        // 6. Top 5 morceaux les plus écoutés
        List<Object[]> rawTopPlayed = entityManager.createQuery(
                "SELECT lh.songidSongs.id, count(lh) FROM ListeningHistory lh " +
                "WHERE lh.songidSongs.id IN :songIds " +
                "GROUP BY lh.songidSongs.id ORDER BY count(lh) DESC", Object[].class)
                .setParameter("songIds", songIds)
                .setMaxResults(5)
                .getResultList();

        List<Map<String, Object>> topPlayed = new ArrayList<>();
        for (Object[] r : rawTopPlayed) {
            Long sid = (Long) r[0];
            Long cnt = (Long) r[1];
            Song s = songMap.get(sid);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("songId", sid);
            item.put("title", s != null ? s.getTitle() : "Titre #" + sid);
            item.put("albumTitle", (s != null && s.getAlbumidAlbums() != null) ? s.getAlbumidAlbums().getTitle() : "Single");
            item.put("count", cnt);
            topPlayed.add(item);
        }
        result.put("topPlayed", topPlayed);

        // 7. Top 5 morceaux les plus likés
        List<Object[]> rawTopLiked = entityManager.createQuery(
                "SELECT l.targetId, count(l) FROM Like l " +
                "WHERE l.targettypeidInteractionTargets.id = 4 AND l.targetId IN :songIds " +
                "GROUP BY l.targetId ORDER BY count(l) DESC", Object[].class)
                .setParameter("songIds", songIds)
                .setMaxResults(5)
                .getResultList();

        List<Map<String, Object>> topLiked = new ArrayList<>();
        for (Object[] r : rawTopLiked) {
            Long sid = (Long) r[0];
            Long cnt = (Long) r[1];
            Song s = songMap.get(sid);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("songId", sid);
            item.put("title", s != null ? s.getTitle() : "Titre #" + sid);
            item.put("albumTitle", (s != null && s.getAlbumidAlbums() != null) ? s.getAlbumidAlbums().getTitle() : "Single");
            item.put("count", cnt);
            topLiked.add(item);
        }
        result.put("topLiked", topLiked);

        // 8. Top 5 morceaux les plus commentés
        List<Object[]> rawTopCommented = entityManager.createQuery(
                "SELECT c.targetId, count(c) FROM Comment c " +
                "WHERE c.targettypeidInteractionTargets.id = 4 AND c.targetId IN :songIds " +
                "GROUP BY c.targetId ORDER BY count(c) DESC", Object[].class)
                .setParameter("songIds", songIds)
                .setMaxResults(5)
                .getResultList();

        List<Map<String, Object>> topCommented = new ArrayList<>();
        for (Object[] r : rawTopCommented) {
            Long sid = (Long) r[0];
            Long cnt = (Long) r[1];
            Song s = songMap.get(sid);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("songId", sid);
            item.put("title", s != null ? s.getTitle() : "Titre #" + sid);
            item.put("albumTitle", (s != null && s.getAlbumidAlbums() != null) ? s.getAlbumidAlbums().getTitle() : "Single");
            item.put("count", cnt);
            topCommented.add(item);
        }
        result.put("topCommented", topCommented);

        // 9. Données démographiques (gestion honnête et documentée)
        result.put("demographics", buildDemographicsPayload());

        return ResponseEntity.ok(RestResponse.buildSuccessResponse(
                HttpStatus.OK,
                "Statistiques calculées avec succès côté serveur",
                result
        ));
    }

    private Map<String, Object> buildDemographicsPayload() {
        Map<String, Object> demo = new LinkedHashMap<>();
        demo.put("available", false);
        demo.put("status", "NOT_COLLECTED");
        demo.put("reason", "Les données démographiques (villes, pays, âges) ne sont pas collectées par la plateforme Mozika conformément à sa politique de confidentialité et de minimisation des données.");
        demo.put("regions", Collections.emptyList());
        demo.put("ageGroups", Collections.emptyList());
        return demo;
    }
}

