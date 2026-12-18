package com.pranit.agent.service;

import com.pranit.agent.model.Review;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.chatclient.ChatClientAgent;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class Reviewers {

    private static final String ROLE = """
            You review talks submitted to DevCon, a conference for Java and Spring developers.
            Score the talk from 1 to 5.
            Name one strength and one concern, each in a single short sentence.
            """;

    private static Agent<String, Review> reviewer(ChatClient.Builder builder, String question) {
        ChatClient client = builder.defaultSystem(ROLE + question).build();
        return ChatClientAgent.of(client, Review.class);
    }

    @Bean
    Agent<String, Review> trackFitReviewer(ChatClient.Builder builder) {
        return reviewer(builder, """
                Your one question: does this talk belong in the track it was submitted to?
                1 means the wrong track. 5 means a perfect fit for the track.
                """);
    }

    @Bean
    Agent<String, Review> audienceReviewer(ChatClient.Builder builder) {
        return reviewer(builder, """
                Your one question: will Java and Spring developers get real value from this talk?
                Check that the level it claims matches what the description promises.
                1 means not worth their hour. 5 means they will talk about it all day.
                """);
    }

    @Bean
    Agent<String, Review> titleReviewer(ChatClient.Builder builder) {
        return reviewer(builder, """
                Your one question: would an attendee pick this session from the schedule?
                Judge only the title and description, as an attendee would see them.
                1 means they would skip it. 5 means a must-see.
                """);
    }
}
