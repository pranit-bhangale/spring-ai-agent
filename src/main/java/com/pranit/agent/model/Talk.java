package com.pranit.agent.model;

import lombok.Builder;

@Builder
public record Talk(String title, String description, String level, String format, Track track) {

    public String toPrompt() {
        return """
                Title: %s
                Description: %s
                Level: %s
                Format: %s
                Track: %s (%s)
                """.formatted(title, description, level, format, track, track.blurb());
    }

}