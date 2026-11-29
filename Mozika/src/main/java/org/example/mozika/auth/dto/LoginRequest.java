package org.example.mozika.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class LoginRequest {

    @NotBlank(message = "L'email est obligatoire")
    @Email(message = "Format d'email invalide")
    private String email;

    public void setEmail(String email) {
        this.email = email != null ? email.trim() : null;
    }

    @NotBlank(message = "Le mot de passe est obligatoire")
    private String password;
}
