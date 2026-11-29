package org.example.mozika.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.example.mozika.models.ContentSubmission;
import org.example.mozika.models.Song;
import org.example.mozika.models.dto.ContentSubmissionSearch;
import org.springframework.web.bind.annotation.*;
import org.example.mozika.services.interfaces.ContentSubmissionService;
import org.example.mozika.repositories.ContentSubmissionRepository;
import org.example.mozika.repositories.SongRepository;
import org.example.mozika.repositories.SubmissionStatuseRepository;
import org.example.mozika.utils.WebUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.validation.BindingResult;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.example.mozika.dto.RestResponse;
import org.example.mozika.exception.ResourceNotFoundException;
import java.util.List;
import org.example.mozika.models.Artist;
import org.example.mozika.models.User;
import org.example.mozika.repositories.ArtistRepository;
import org.example.mozika.services.ServiceNotifications;

@RestController
@RequestMapping("/contentsubmissions")
@Tag(name = "Content submission", description = "Content submission Management APIs")
public class ContentSubmissionController  {
	private final ContentSubmissionService contentsubmissionService;
	private final ContentSubmissionRepository contentSubmissionRepository;
	private final SongRepository songRepository;
	private final SubmissionStatuseRepository submissionStatuseRepository;
	private final ArtistRepository artistRepository;
	private final ServiceNotifications serviceNotifications;

	public ContentSubmissionController(ContentSubmissionService contentsubmissionService,
	                                   ContentSubmissionRepository contentSubmissionRepository,
	                                   SongRepository songRepository,
	                                   SubmissionStatuseRepository submissionStatuseRepository,
	                                   ArtistRepository artistRepository,
	                                   ServiceNotifications serviceNotifications) {
	   this.contentsubmissionService = contentsubmissionService;
	   this.contentSubmissionRepository = contentSubmissionRepository;
	   this.songRepository = songRepository;
	   this.submissionStatuseRepository = submissionStatuseRepository;
	   this.artistRepository = artistRepository;
	   this.serviceNotifications = serviceNotifications;
	}

	@Operation(
	    summary = "Retrieve all content submission",
	    description = "Get a paginated and sorted list of content submission items. Returns an empty list if no data is found."
	)
	@ApiResponses({
	    @ApiResponse(
	        responseCode = "200",
	        description = "Successfully retrieved the paginated list of content submission",
	        content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))
	    ),
	    @ApiResponse(
	        responseCode = "204",
	        description = "No content submission found"
	    )
	})
	@GetMapping
	public ResponseEntity<RestResponse<Page<ContentSubmission>>> getAllContentSubmissions(
	    @Parameter(description = "Page number (0-indexed)", example = "0")
	    @RequestParam(defaultValue = "0") int page,
	
	    @Parameter(description = "Size of the page", example = "10")
	    @RequestParam(defaultValue = "10") int size,
	
	    @Parameter(
	        description = "Sorting criteria in the format: property,(asc|desc). "
	                + "Multiple sort criteria can be passed using semicolon separator. "
	                + "Example: id,asc;name,desc",
	        example = "id,asc"
	    )
	    @RequestParam(defaultValue = "id,asc") String sortParam) {
	
	    Sort sortObj = WebUtils.createSortObject(sortParam);
	    Pageable pageable = PageRequest.of(page, size, sortObj);
	    Page<ContentSubmission> contentsubmissions = contentsubmissionService.getAllContentSubmission(pageable);
	
	    String message = contentsubmissions.hasContent() ? "content submission retrieved successfully" : "No content submission found";
	
	    RestResponse<Page<ContentSubmission>> response = RestResponse.buildSuccessResponse(
	            HttpStatus.OK,
	            message,
	            contentsubmissions
	    );
	    return ResponseEntity.status(HttpStatus.OK).body(response);
	}
	@Operation(
	    summary = "Retrieve all content submission",
	    description = "Get a paginated and sorted list of content submission items. Returns an empty list if no data is found."
	)
	@ApiResponses({
	    @ApiResponse(
	        responseCode = "200",
	        description = "Successfully retrieved the paginated list of content submission",
	        content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))
	    ),
	    @ApiResponse(
	        responseCode = "204",
	        description = "No content submission found"
	    )
	})
	@PostMapping("/search")
	public ResponseEntity<RestResponse<Page<ContentSubmission>>> getAllContentSubmissions(
	    @Parameter(description = "Page number (0-indexed)", example = "0")
	    @RequestParam(defaultValue = "0") int page,
	
	    @Parameter(description = "Size of the page", example = "10")
	    @RequestParam(defaultValue = "10") int size,
	
	    @Parameter(
	        description = "Sorting criteria in the format: property,(asc|desc). "
	                + "Multiple sort criteria can be passed using semicolon separator. "
	                + "Example: id,asc;name,desc",
	        example = "id,asc"
	    )
	    @RequestParam(defaultValue = "id,asc") String sortParam,
	    @RequestBody ContentSubmissionSearch object) {
	
	    Sort sortObj = WebUtils.createSortObject(sortParam);
	    Pageable pageable = PageRequest.of(page, size, sortObj);
	    Page<ContentSubmission> contentsubmissions = contentsubmissionService.getAllContentSubmission(pageable, object);
	
	    String message = contentsubmissions.hasContent() ? "content submission retrieved successfully" : "No content submission found";
	
	    RestResponse<Page<ContentSubmission>> response = RestResponse.buildSuccessResponse(
	            HttpStatus.OK,
	            message,
	            contentsubmissions
	    );
	    return ResponseEntity.status(HttpStatus.OK).body(response);
	}
	@Operation(
	    summary = "Get content submission by ID",
	    description = "Retrieve a specific content submission item by its ID"
	)
	@ApiResponses({
	    @ApiResponse(
	        responseCode = "200",
	        description = "Successfully retrieved the content submission",
	        content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))
	    ),
	    @ApiResponse(
	        responseCode = "404",
	        description = "Content submission not found with the provided ID"
	    )
	})
	@GetMapping("/{id}")
	public ResponseEntity<RestResponse<ContentSubmission>> getContentSubmissionById(
	    @Parameter(description = "ID of the content submission to retrieve", required = true)
	    @PathVariable Long id
	) {
	    ContentSubmission contentsubmission = contentsubmissionService.getContentSubmissionById(id);
	    RestResponse<ContentSubmission> response = RestResponse.buildSuccessResponse(HttpStatus.OK,
	            "content submission retrieved successfully", contentsubmission);
	    return ResponseEntity.ok(response);
	}
	@Operation(
	     summary = "Export Content submission to CSV",
	     description = "Generate a CSV file from a provided list of Content submission objects."
	)
	@ApiResponses({
	   @ApiResponse(
	   responseCode = "200",
	   description = "CSV file successfully generated",
	   content = @Content(mediaType = "text/csv")
	   ),
	   @ApiResponse(
	   responseCode = "400",
	   description = "Invalid or empty list provided"
	   )
	})
	@PostMapping(value = "/export/csv", consumes = "application/json", produces = "text/csv")
	public ResponseEntity<byte[]> exportContentSubmissionToCsv(@RequestBody List<ContentSubmission> contentsubmission) {
	  
	  String csvContent = contentsubmissionService.exportContentSubmissionToCSV(contentsubmission);
	  
	  return ResponseEntity.ok()
	   .header("Content-Disposition", "attachment; filename=data.csv")
	   .contentType(org.springframework.http.MediaType.TEXT_PLAIN)
	   .body(csvContent.getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}
 

	@Operation(
	    summary = "Create new content submission",
 
	    description = "Create a new content submission item with the provided information"
	)
	@ApiResponses({
	    @ApiResponse(
	        responseCode = "201",
	        description = "Content submission created successfully",
	        content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))
	    ),
	    @ApiResponse(
	        responseCode = "400",
	        description = "Invalid content submission supplied"
	    )
	})
	@PostMapping
	public ResponseEntity<?> createContentSubmission(
	    @Parameter(description = "Content submission object to be created", required = true)
	    @RequestBody @Valid ContentSubmission contentsubmission
	    ,BindingResult bindingResult
	) {
	    if (bindingResult.hasErrors()) {
	       HashMap<String, String> errors = new HashMap<>();
	       bindingResult.getFieldErrors().forEach(error -> {
	           errors.put(error.getField(), error.getDefaultMessage());
	       });
	       RestResponse<HashMap<String, String>> errorResponse =
	       RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST,
	       "Validation failed", errors);
	
	       return ResponseEntity.badRequest().body(errorResponse);
	    }
	    ContentSubmission newContentSubmission = contentsubmissionService.createContentSubmission(contentsubmission);
	    RestResponse<ContentSubmission> response = RestResponse.buildSuccessResponse(HttpStatus.CREATED,
	            "content submission created successfully", newContentSubmission);
	    return ResponseEntity.status(HttpStatus.CREATED).body(response);
	}

 
	@Operation(
	    summary = "Update existing content submission",

	    description = "Update an existing content submission item with the provided information"
	)
	@ApiResponses({
	    @ApiResponse(
	        responseCode = "200",
	        description = "Content submission updated successfully",
	        content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))
	    ),
	    @ApiResponse(
	        responseCode = "404",
	        description = "Content submission not found with the provided ID"
	    ),
	    @ApiResponse(
	        responseCode = "400",
	        description = "Invalid content submission supplied"
	    )
	})
	@PutMapping("/{id}")
	public ResponseEntity<?> updateContentSubmission(
	    @Parameter(description = "ID of the content submission to update", required = true)
	    @PathVariable Long id,
	    @Parameter(description = "Updated content submission object", required = true)
	    @RequestBody @Valid ContentSubmission contentsubmission
	    ,BindingResult bindingResult
	) {
	    if (bindingResult.hasErrors()) {
	       HashMap<String, String> errors = new HashMap<>();
	       bindingResult.getFieldErrors().forEach(error -> {
	           errors.put(error.getField(), error.getDefaultMessage());
	       });
	       RestResponse<HashMap<String, String>> errorResponse =
	       RestResponse.buildErrorResponse(HttpStatus.BAD_REQUEST,
	       "Validation failed", errors);
	
	       return ResponseEntity.badRequest().body(errorResponse);
	    }
	    ContentSubmission updateContentSubmission = contentsubmissionService.updateContentSubmission(id, contentsubmission);
	    RestResponse<ContentSubmission> response = RestResponse.buildSuccessResponse(HttpStatus.OK,
	            "content submission updated successfully", updateContentSubmission);
	    return ResponseEntity.ok(response);
	}


	@Operation(
	    summary = "Delete content submission",

	    description = "Delete a content submission item by its ID. Returns success even if content submission was already deleted."
	)
	@ApiResponses({
	    @ApiResponse(
	        responseCode = "200",
	        description = "Content submission deleted successfully or already deleted"
	    )
	})
	@DeleteMapping("/{id}")
	public ResponseEntity<RestResponse<Void>> deleteContentSubmissionById(
	    @Parameter(description = "ID of the content submission to delete", required = true)
	    @PathVariable Long id
	) {
		try {
			contentsubmissionService.getContentSubmissionById(id);
			contentsubmissionService.deleteContentSubmission(id);
			return ResponseEntity.ok(
				RestResponse.buildSuccessResponse(
					HttpStatus.OK,
					"content submission deleted successfully",
					null
				)
			);
		}catch (ResourceNotFoundException ex) {
			return ResponseEntity.ok(
				RestResponse.buildSuccessResponse(
					HttpStatus.OK,
					"content submission already deleted or does not exist",
					null
				)
			);
		}
	}

	/**
	 * Validation administrative : publie la chanson liée et marque la soumission comme validée.
	 * POST /contentsubmissions/{id}/validate
	 */
	@Operation(summary = "Valider une soumission (admin)", description = "Publie la chanson associée et marque la soumission comme validée (statut done).")
	@PostMapping("/{id}/validate")
	public ResponseEntity<RestResponse<Map<String, Object>>> validateSubmission(
	        @PathVariable Long id) {
	    ContentSubmission submission = contentSubmissionRepository.findById(id)
	            .orElseThrow(() -> new ResourceNotFoundException("ContentSubmission not found: " + id));

	    Song validatedSong = null;

	    // 1. Publier la chanson liée
	    if (submission.getSongId() != null) {
	        Optional<Song> songOpt = songRepository.findById(submission.getSongId());
	        if (songOpt.isPresent()) {
	            validatedSong = songOpt.get();
	            validatedSong.setIsPublished(true);
	            songRepository.save(validatedSong);
	        }
	    }

	    // 2. Mettre à jour le statut : done (id=3)
	    submissionStatuseRepository.findById(3L).ifPresent(submission::setStatusidSubmissionStatuses);
	    submission.setProcessedAt(LocalDateTime.now());
	    submission.setErrorMessage(null);
	    contentSubmissionRepository.save(submission);

	    // 3. Envoyer une notification à l'artiste soumetteur
	    try {
	        Artist artist = submission.getArtistidArtists();
	        if (artist != null && artist.getUseridUsers() != null) {
	            User userArtiste = artist.getUseridUsers();
	            String titre = validatedSong != null ? validatedSong.getTitle() : "votre chanson";
	            String message = "Votre chanson « " + titre + " » a été validée et est maintenant disponible sur la plateforme !";
	            serviceNotifications.creer(userArtiste, "SUBMISSION_VALIDATED", message, "SONG",
	                    validatedSong != null ? validatedSong.getId() : null);
	        }
	    } catch (Exception ex) {
	        // La notification n'est pas bloquante : on log et on continue
	        org.slf4j.LoggerFactory.getLogger(getClass()).warn("Notification de validation non envoyée : {}", ex.getMessage());
	    }

	    Map<String, Object> data = new HashMap<>();
	    data.put("submissionId", submission.getId());
	    data.put("songId", submission.getSongId());
	    data.put("statut", "done");
	    return ResponseEntity.ok(RestResponse.buildSuccessResponse(HttpStatus.OK, "Soumission validée et chanson publiée.", data));
	}

	/**
	 * Rejet administratif : supprime la chanson non publiée et marque la soumission en erreur.
	 * POST /contentsubmissions/{id}/reject
	 */
	@Operation(summary = "Refuser une soumission (admin)", description = "Marque la soumission comme refusée (statut error) et supprime la chanson non publiée.")
	@PostMapping("/{id}/reject")
	public ResponseEntity<RestResponse<Map<String, Object>>> rejectSubmission(
	        @PathVariable Long id,
	        @RequestBody Map<String, String> body) {
	    ContentSubmission submission = contentSubmissionRepository.findById(id)
	            .orElseThrow(() -> new ResourceNotFoundException("ContentSubmission not found: " + id));

	    String reason = body != null ? body.getOrDefault("reason", "Refusé par l'administrateur") : "Refusé par l'administrateur";

	    Song rejectedSong = null;

	    // 1. Supprimer la chanson non publiée (si elle existe et n'est pas publiée)
	    if (submission.getSongId() != null) {
	        Optional<Song> songOpt = songRepository.findById(submission.getSongId());
	        if (songOpt.isPresent()) {
	            rejectedSong = songOpt.get();
	            if (Boolean.FALSE.equals(rejectedSong.getIsPublished())) {
	                songRepository.delete(rejectedSong);
	            }
	        }
	    }

	    // 2. Mettre à jour le statut : error (id=4)
	    submissionStatuseRepository.findById(4L).ifPresent(submission::setStatusidSubmissionStatuses);
	    submission.setProcessedAt(LocalDateTime.now());
	    submission.setErrorMessage(reason);
	    contentSubmissionRepository.save(submission);

	    // 3. Notifier l'artiste du refus
	    try {
	        Artist artist = submission.getArtistidArtists();
	        if (artist != null && artist.getUseridUsers() != null) {
	            User userArtiste = artist.getUseridUsers();
	            String titre = rejectedSong != null ? rejectedSong.getTitle() : "votre chanson";
	            String message = "Votre soumission « " + titre + " » a été refusée. Raison : " + reason;
	            serviceNotifications.creer(userArtiste, "SUBMISSION_REJECTED", message, "SUBMISSION", submission.getId());
	        }
	    } catch (Exception ex) {
	        org.slf4j.LoggerFactory.getLogger(getClass()).warn("Notification de rejet non envoyée : {}", ex.getMessage());
	    }

	    Map<String, Object> data = new HashMap<>();
	    data.put("submissionId", submission.getId());
	    data.put("statut", "error");
	    data.put("reason", reason);
	    return ResponseEntity.ok(RestResponse.buildSuccessResponse(HttpStatus.OK, "Soumission refusée.", data));
	}


}
