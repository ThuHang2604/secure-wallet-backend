package com.ewallet.dto.user;

import java.text.Normalizer;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** The whole of what a user may change about themselves: anything else in the body is ignored. */
@Data
public class UpdateProfileRequest {

    private static final int MAX_CHARACTERS = 100;

    @NotBlank(message = "Display name is required")
    @Schema(maxLength = MAX_CHARACTERS, example = "Nguyễn Thị Minh Khai",
            description = "Any script. Surrounding spaces are removed; control and invisible characters are refused")
    private String displayName;

    // Vietnamese can arrive with the accents as separate characters, which would count towards the
    // limit and make equal names differ. Runs during deserialization, before validation
    public void setDisplayName(String displayName) {
        this.displayName = displayName == null ? null
                : Normalizer.normalize(displayName.strip(), Normalizer.Form.NFC);
    }

    // Code points, as the database counts them. @Size would count an emoji as two
    @JsonIgnore
    @AssertTrue(message = "Display name must be at most " + MAX_CHARACTERS + " characters")
    public boolean isDisplayNameWithinLimit() {
        return displayName == null || displayName.codePointCount(0, displayName.length()) <= MAX_CHARACTERS;
    }

    // Line breaks, direction overrides and the like can disguise what is shown to someone else
    @JsonIgnore
    @AssertTrue(message = "Display name contains characters that are not allowed")
    public boolean isDisplayNamePrintable() {
        return displayName == null || displayName.codePoints().noneMatch(character ->
                switch (Character.getType(character)) {
                    case Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.LINE_SEPARATOR,
                            Character.PARAGRAPH_SEPARATOR -> true;
                    default -> false;
                });
    }
}
