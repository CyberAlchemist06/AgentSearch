package com.scout.score;

import java.util.List;

public record Score(int matchScore, String seniorityFit, List<String> matchedSignals,
                    List<String> missingGaps, String resumeTweak, String recommendation) {
}
