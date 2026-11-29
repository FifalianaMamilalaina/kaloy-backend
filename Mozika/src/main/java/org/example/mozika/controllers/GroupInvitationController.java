package org.example.mozika.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.mozika.auth.EmailService;
import org.example.mozika.dto.RestResponse;
import org.example.mozika.models.*;
import org.example.mozika.repositories.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/artistgroupmembers/invite")
@Tag(name = "Group Member Invitations", description = "Gestion des invitations par e-mail et intégration des membres de groupe")
public class GroupInvitationController {

    private final GroupMemberInvitationRepository invitationRepository;
    private final ArtistRepository artistRepository;
    private final ArtistGroupMemberRepository groupMemberRepository;
    private final InstrumentRoleRepository instrumentRoleRepository;
    private final MemberStatuseRepository memberStatuseRepository;
    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationTypeRepository notificationTypeRepository;
    private final EmailService emailService;

    public GroupInvitationController(GroupMemberInvitationRepository invitationRepository,
                                     ArtistRepository artistRepository,
                                     ArtistGroupMemberRepository groupMemberRepository,
                                     InstrumentRoleRepository instrumentRoleRepository,
                                     MemberStatuseRepository memberStatuseRepository,
                                     UserRepository userRepository,
                                     NotificationRepository notificationRepository,
                                     NotificationTypeRepository notificationTypeRepository,
                                     EmailService emailService) {
        this.invitationRepository = invitationRepository;
        this.artistRepository = artistRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.instrumentRoleRepository = instrumentRoleRepository;
        this.memberStatuseRepository = memberStatuseRepository;
        this.userRepository = userRepository;
        this.notificationRepository = notificationRepository;
        this.notificationTypeRepository = notificationTypeRepository;
        this.emailService = emailService;
    }

    public static class InviteRequest {
        public Long groupArtistId;
        public String invitedEmail;
        public String invitedName;
        public Long roleInstrumentId;
        public String photoUrl;
    }

    public static class AcceptRequest {
        public String token;
        public Long userId;
    }

    @Operation(summary = "Inviter un membre par email dans un groupe d'artistes")
    @PostMapping
    public ResponseEntity<?> inviterMembre(@RequestBody InviteRequest req) {
        if (req.groupArtistId == null) {
            return ResponseEntity.badRequest().body(RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST, "groupArtistId requis", null));
        }

        Optional<Artist> groupOpt = artistRepository.findById(req.groupArtistId);
        if (groupOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(RestResponse.buildErrorResponse(HttpStatus.NOT_FOUND, "Groupe artiste introuvable", null));
        }
        Artist group = groupOpt.get();

        InstrumentRole role = null;
        if (req.roleInstrumentId != null) {
            role = instrumentRoleRepository.findById(req.roleInstrumentId).orElse(null);
        }
        String roleName = role != null ? role.getLabel() : "Membre du groupe";

        // Si pas d'email fourni : ajout direct immédiat du membre sans envoi d'invitation
        if (req.invitedEmail == null || req.invitedEmail.isBlank()) {
            ArtistGroupMember member = new ArtistGroupMember();
            member.setGroupartistidArtists(group);
            member.setFullName(req.invitedName != null && !req.invitedName.isBlank() ? req.invitedName.trim() : "Membre");
            member.setRoleinstrumentidInstrumentRoles(role);
            member.setPhotoUrl(req.photoUrl);
            member.setCreatedAt(LocalDateTime.now());
            memberStatuseRepository.findById(1L).ifPresent(member::setStatusidMemberStatuses);
            ArtistGroupMember saved = groupMemberRepository.save(member);

            return ResponseEntity.status(HttpStatus.CREATED).body(RestResponse.buildSuccessResponse(
                    HttpStatus.CREATED,
                    "Membre " + saved.getFullName() + " ajouté directement au groupe avec succès.",
                    saved
            ));
        }

        // Cas avec invitation par email :
        String token = UUID.randomUUID().toString();
        GroupMemberInvitation invitation = new GroupMemberInvitation();
        invitation.setGroupArtist(group);
        invitation.setInvitedEmail(req.invitedEmail.trim().toLowerCase());
        invitation.setInvitedName(req.invitedName != null ? req.invitedName.trim() : req.invitedEmail.trim());
        invitation.setRoleInstrument(role);
        invitation.setInvitationToken(token);
        invitation.setStatus("PENDING");
        invitation.setCreatedAt(LocalDateTime.now());
        invitation.setExpiresAt(LocalDateTime.now().plusDays(7));

        // Vérifier si un compte existe déjà avec cet email
        Optional<User> existingUser = userRepository.findAll().stream()
                .filter(u -> u.getEmail() != null && u.getEmail().equalsIgnoreCase(req.invitedEmail.trim()))
                .findFirst();
        existingUser.ifPresent(invitation::setInvitedUser);

        GroupMemberInvitation savedInv = invitationRepository.save(invitation);

        // Création du membre de groupe avec statut en attente
        ArtistGroupMember member = new ArtistGroupMember();
        member.setGroupartistidArtists(group);
        member.setFullName(invitation.getInvitedName());
        member.setRoleinstrumentidInstrumentRoles(role);
        member.setPhotoUrl(req.photoUrl);
        member.setCreatedAt(LocalDateTime.now());
        // Status 1 = Actif ou premier disponible
        memberStatuseRepository.findAll().stream().findFirst().ifPresent(member::setStatusidMemberStatuses);
        ArtistGroupMember savedMember = groupMemberRepository.save(member);

        // Envoyer email d'invitation
        String acceptUrl = "http://localhost:5173/account?invitationToken=" + token;
        emailService.sendGroupInvitationEmail(
                invitation.getInvitedEmail(),
                group.getStageName(),
                invitation.getInvitedName(),
                roleName,
                acceptUrl
        );

        // Notification in-app si utilisateur déjà existant
        if (existingUser.isPresent()) {
            try {
                Notification notif = new Notification();
                notif.setUseridUsers(existingUser.get());
                notificationTypeRepository.findAll().stream().findFirst().ifPresent(notif::setTypeidNotificationTypes);
                notif.setContent("Le groupe « " + group.getStageName() + " » vous a invité à rejoindre sa formation en tant que " + roleName + " !");
                notif.setIsRead(false);
                notif.setCreatedAt(LocalDateTime.now());
                notificationRepository.save(notif);
            } catch (Exception ignored) {}
        }

        Map<String, Object> resp = new HashMap<>();
        resp.put("invitationId", savedInv.getId());
        resp.put("token", token);
        resp.put("memberId", savedMember.getId());
        resp.put("groupName", group.getStageName());
        resp.put("invitedEmail", invitation.getInvitedEmail());
        resp.put("invitedName", invitation.getInvitedName());
        resp.put("role", roleName);
        resp.put("status", "INVITED");

        return ResponseEntity.status(HttpStatus.CREATED).body(RestResponse.buildSuccessResponse(
                HttpStatus.CREATED,
                "Invitation envoyée par email à " + invitation.getInvitedEmail() + " avec succès.",
                resp
        ));
    }

    @Operation(summary = "Vérifier la validité d'un jeton d'invitation")
    @GetMapping("/verify")
    public ResponseEntity<?> verifierJeton(@RequestParam("token") String token) {
        Optional<GroupMemberInvitation> invOpt = invitationRepository.findByInvitationToken(token);
        if (invOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(RestResponse.buildErrorResponse(HttpStatus.NOT_FOUND, "Invitation invalide ou introuvable", null));
        }

        GroupMemberInvitation inv = invOpt.get();
        if (inv.getExpiresAt().isBefore(LocalDateTime.now())) {
            inv.setStatus("EXPIRED");
            invitationRepository.save(inv);
            return ResponseEntity.badRequest().body(RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST, "Cette invitation a expiré", null));
        }

        Map<String, Object> data = new HashMap<>();
        data.put("id", inv.getId());
        data.put("token", inv.getInvitationToken());
        data.put("groupName", inv.getGroupArtist().getStageName());
        data.put("invitedEmail", inv.getInvitedEmail());
        data.put("invitedName", inv.getInvitedName());
        data.put("role", inv.getRoleInstrument() != null ? inv.getRoleInstrument().getLabel() : "Membre");
        data.put("status", inv.getStatus());

        return ResponseEntity.ok(RestResponse.buildSuccessResponse(HttpStatus.OK, "Invitation valide", data));
    }

    @Operation(summary = "Accepter une invitation et associer son compte au groupe")
    @PostMapping("/accept")
    public ResponseEntity<?> accepterInvitation(@RequestBody AcceptRequest req) {
        if (req.token == null || req.token.isBlank()) {
            return ResponseEntity.badRequest().body(RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST, "Token requis", null));
        }

        Optional<GroupMemberInvitation> invOpt = invitationRepository.findByInvitationToken(req.token.trim());
        if (invOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(RestResponse.buildErrorResponse(HttpStatus.NOT_FOUND, "Invitation introuvable", null));
        }

        GroupMemberInvitation inv = invOpt.get();
        if ("ACCEPTED".equalsIgnoreCase(inv.getStatus())) {
            return ResponseEntity.ok(RestResponse.buildSuccessResponse(HttpStatus.OK, "Cette invitation a déjà été acceptée.", inv));
        }

        inv.setStatus("ACCEPTED");
        if (req.userId != null) {
            userRepository.findById(req.userId).ifPresent(inv::setInvitedUser);
        }
        invitationRepository.save(inv);

        return ResponseEntity.ok(RestResponse.buildSuccessResponse(
                HttpStatus.OK,
                "Félicitations ! Vous faites désormais officiellement partie du groupe " + inv.getGroupArtist().getStageName() + ".",
                inv
        ));
    }
}

