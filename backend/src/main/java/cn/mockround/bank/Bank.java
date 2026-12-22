package cn.mockround.bank;

import java.time.LocalDateTime;
import java.util.List;

public final class Bank {
    private Bank() {}

    public record Topic(long id, String name, String directions, String summary) {
        public boolean supports(String direction) {
            return List.of(directions.split(",")).contains(direction);
        }
    }

    public record Material(long id, String family, int revision, long topicId, String title, String url,
                           String notes, String content, String state, LocalDateTime createdAt) {}

    public record Item(String point, double max, String grading, String mistake, String followUp,
                       String clarify, long materialId, String quote) {}

    public record Trial(String type, String answer, List<Double> scores, String reason, String next) {}

    public record Body(String reference, String hint, String origin, List<Item> items, List<Trial> trials) {
        public double total() {
            return items.stream().mapToDouble(Item::max).sum();
        }
    }

    public record Draft(long topicId, String concept, String difficulty, String kind, String prompt, Body body) {}

    public record Summary(long id, String family, int revision, long topicId, String concept,
                          String difficulty, String kind, String prompt) {}

    public record Question(long id, String family, int revision, long topicId, String concept,
                           String difficulty, String kind, String prompt, Body body, String state,
                           String reviewNote, List<Integer> invalidItems, LocalDateTime createdAt) {
        public Summary summary() {
            return new Summary(id, family, revision, topicId, concept, difficulty, kind, prompt);
        }

        public Draft draft() {
            return new Draft(topicId, concept, difficulty, kind, prompt, body);
        }
    }

    public record Source(long id, String title, String url, int revision, String quote, boolean withdrawn) {}

    public record Explanation(String reference, List<String> points, List<Source> sources) {}
}
