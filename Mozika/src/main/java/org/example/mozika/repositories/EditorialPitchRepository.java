package org.example.mozika.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.example.mozika.models.EditorialPitch;
import org.example.mozika.models.Artist;
import org.example.mozika.models.Song;
import java.util.List;

public interface EditorialPitchRepository extends JpaRepository<EditorialPitch, Long>, JpaSpecificationExecutor<EditorialPitch> {
    List<EditorialPitch> findByArtistOrderBySubmittedAtDesc(Artist artist);
    List<EditorialPitch> findByStatusOrderBySubmittedAtDesc(String status);
    List<EditorialPitch> findBySong(Song song);
}

