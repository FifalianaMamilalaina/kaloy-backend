package org.example.mozika.models;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Setter
@Getter
@Entity
@Table(name="editorial_pitches")
public class EditorialPitch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name="id", unique = true, nullable = false)
    private Long id;

    @ManyToOne
    @JoinColumn(name="song_id", nullable = false)
    @NotNull(message = "Song cannot be null")
    private Song song;

    @ManyToOne
    @JoinColumn(name="artist_id", nullable = false)
    @NotNull(message = "Artist cannot be null")
    private Artist artist;

    @ManyToOne
    @JoinColumn(name="editorial_playlist_id", nullable = true)
    private EditorialPlaylist editorialPlaylist;

    @Column(name="pitch_note", nullable = true, length = 2000)
    private String pitchNote;

    @Column(name="status", nullable = false)
    @NotNull
    private String status = "PENDING"; // PENDING, ACCEPTED, REJECTED

    @Column(name="curator_feedback", nullable = true, length = 1000)
    private String curatorFeedback;

    @Column(name="submitted_at", nullable = false)
    private LocalDateTime submittedAt = LocalDateTime.now();

    @Column(name="reviewed_at", nullable = true)
    private LocalDateTime reviewedAt;
}

