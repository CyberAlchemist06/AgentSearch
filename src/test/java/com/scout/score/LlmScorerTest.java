package com.scout.score;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LlmScorerTest {
    private final ObjectMapper json = new ObjectMapper();
    private final LlmScorer scorer = new LlmScorer(null, json, "test-key", LlmScorer.DEFAULT_MODEL, "test resume");

    @Test
    void addsRubricPointsAndValidatesGeminiFields() throws Exception {
        String score = """
                {"coreStack":39,"levelAndScope":27,"domain":15,"indiaLocation":10,
                 "seniorityFit":"Staff IC","matchedSignals":["Kafka"],"missingGaps":[],
                 "resumeTweak":"Highlight event-driven design.","recommendation":"Apply"}
                """;
        assertEquals(91, scorer.parseResponse(response(score)).matchScore());
        assertThrows(IOException.class, () -> scorer.parseResponse(response(score.replace("39", "41"))));
        assertThrows(IOException.class, () -> scorer.parseResponse(response(score.replace("[\"Kafka\"]", "[42]"))));
        assertThrows(IOException.class, () -> scorer.parseResponse("{\"candidates\":[]}"));
    }

    private String response(String score) {
        var response = json.createObjectNode();
        response.putArray("candidates").addObject().put("finishReason", "STOP")
                .putObject("content").putArray("parts").addObject().put("text", score);
        return response.toString();
    }
}
