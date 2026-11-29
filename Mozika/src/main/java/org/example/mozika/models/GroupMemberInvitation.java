package org.example.mozika.models;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Setter
@Getter
@Entity
@Table(name="group_member_invitations")
public class GroupMemberInvitation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name="id", unique = true, nullable = false)
    private Long id;

    @ManyToOne
    @JoinColumn(name="group_artist_id", nullable = false)
    @NotNull(message = "GroupArtist cannot be null")
    private Artist groupArtist;

    @Column(name="invited_email", nullable = false)
    @NotBlank(message = "InvitedEmail cannot be blank")
    @Size(max = 255)
    private String invitedEmail;

    @Column(name="invited_name", nullable = true)
    @Size(max = 100)
    private String invitedName;

    @ManyToOne
    @JoinColumn(name="role_instrument_id")
    private InstrumentRole roleInstrument;

    @Column(name="status", nullable = false)
    @NotNull
    private String status = "PENDING"; // PENDING, ACCEPTED, DECLINED, EXPIRED

    @Column(name="invitation_token", unique = true, nullable = false)
    @NotBlank
    private String invitationToken;

    @ManyToOne
    @JoinColumn(name="invited_user_id")
    private User invitedUser;

    @Column(name="created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name="expires_at", nullable = false)
    private LocalDateTime expiresAt = LocalDateTime.now().plusDays(7);
}

