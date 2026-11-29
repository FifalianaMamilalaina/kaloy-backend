package org.example.mozika.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.example.mozika.models.GroupMemberInvitation;
import org.example.mozika.models.Artist;
import java.util.List;
import java.util.Optional;

public interface GroupMemberInvitationRepository extends JpaRepository<GroupMemberInvitation, Long>, JpaSpecificationExecutor<GroupMemberInvitation> {
    Optional<GroupMemberInvitation> findByInvitationToken(String invitationToken);
    List<GroupMemberInvitation> findByGroupArtist(Artist groupArtist);
    List<GroupMemberInvitation> findByInvitedEmail(String invitedEmail);
}

