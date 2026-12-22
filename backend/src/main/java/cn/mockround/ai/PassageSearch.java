package cn.mockround.ai;

import cn.mockround.bank.Bank.*;
import cn.mockround.bank.BankService;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** On-demand BM25 over the current topic. Chinese bigrams do not depend on a tokenizer service. */
@Service
public class PassageSearch {
    public record Passage(long materialId, String text) {}
    record Document(Passage passage, Map<String, Integer> terms, int length) {}
    record Match(Passage passage, double score) {}

    private static final Pattern TERM = Pattern.compile("[a-z0-9_]+|[\\p{IsHan}]+");
    private final BankService bank;

    public PassageSearch(BankService bank) { this.bank = bank; }

    public List<Passage> retrieve(Question question, String answer) {
        var bound = question.body().items().stream().map(Item::materialId).collect(Collectors.toSet());
        var docs = bank.supplements(question.topicId()).stream().filter(m -> !bound.contains(m.id()))
                .flatMap(m -> chunks(m).stream())
                .limit(2000).toList();
        return rank(question.concept() + " " + question.prompt() + " " + answer, docs, 2);
    }

    private static List<Passage> chunks(Material material) {
        List<Passage> passages = new ArrayList<>();
        for (String part : material.content().split("\\R+|(?<=。)")) {
            for (int start = 0; start < part.length(); start += 480) {
                String text = part.substring(start, Math.min(part.length(),start + 520)).strip();
                if (!text.isEmpty()) passages.add(new Passage(material.id(),text));
            }
        }
        return passages;
    }

    static List<String> tokens(String text) {
        var matcher = TERM.matcher(text.toLowerCase(Locale.ROOT));
        List<String> tokens = new ArrayList<>();
        while (matcher.find()) {
            String word = matcher.group();
            if (word.charAt(0)<128) tokens.add(word);
            else for (int n=0; n+1<word.length(); n++) tokens.add(word.substring(n,n+2));
        }
        return tokens;
    }

    static List<Passage> rank(String query, List<Passage> docs, int limit) {
        if (docs.isEmpty()) return List.of();
        var terms = new HashSet<>(tokens(query));
        Map<String, Integer> frequencies = new HashMap<>();
        var index = docs.stream().map(p -> {
            var all = tokens(p.text());
            var counts = new HashMap<String, Integer>();
            for (String term : all) if (terms.contains(term)) counts.merge(term,1,Integer::sum);
            counts.keySet().forEach(term -> frequencies.merge(term,1,Integer::sum));
            return new Document(p, counts, all.size());
        }).toList();
        double avg = Math.max(1, index.stream().mapToInt(Document::length).average().orElse(1));
        return index.stream().map(doc -> {
            double score = 0;
            for (var t : doc.terms().entrySet()) {
                int df = frequencies.get(t.getKey());
                double idf = Math.log(1 + (docs.size() - df + 0.5)/(df + 0.5));
                score += idf * t.getValue() * 2.2 / (t.getValue() + 1.2 * (0.25 + 0.75 * doc.length()/avg));
            }
            return new Match(doc.passage(), score);
        }).filter(m -> m.score() > 0.7).sorted(Comparator.comparingDouble(Match::score).reversed())
                .limit(limit).map(Match::passage).toList();
    }
}
