package cn.mockround.ai;

import cn.mockround.bank.Bank.Source;
import java.util.List;

public final class Evaluation {
    private Evaluation() {}

    public record Turn(String question, String answer) {}
    public record Decision(int index, String status, double score, String evidence, int turn,
                           String reason, int extra, String question) {}
    public record Judgment(List<Decision> items, String advice) {}

    /** Persist only stable identifiers. Source excerpts are resolved against versioned material on display. */
    public record Line(int index, String status, double score, String evidence, int turn,
                       String reason, Long extraId, String extraQuote, String question) {}
    public record Grade(List<Line> items, String advice) {}
    public record Mark(int index, String point, String status, double score, double max, String evidence,
                       int turn, String reason, Source source, Source extra) {}
    public record Result(List<Mark> items, double score, double max, int assessed, String advice) {}
    public record Next(int index, String question, String trigger) {}
}
