package com.luma.ai;

import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import static com.luma.ai.ResearchStore.Citation;

/** Buffer one claim until its citations can be resolved. Never stream raw provider text. */
final class Evidence {
    private static final Pattern INSTRUCTION = Pattern.compile(
            "(?i)ignore (?:all |the |any )?(?:previous|prior|above|earlier|system)|disregard .*instructions|"
            + "system (?:prompt|message)|developer message|(?:reveal|print|exfiltrate) .*secret|"
            + "<\\|(?:im_start|system|assistant)|^\\s*(?:assistant|system|developer)\\s*:");
    private static final Pattern REFERENCE = Pattern.compile("\\[(\\d{1,2})]");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}0-9])\\d+(?:[.,]\\d+)*");
    private static final Pattern UNSAFE = Pattern.compile(
            "(?i)https?://|www\\.|<[^>]+>|(?:page|chapter|source|document)\\s*#?\\d+|[\\[\\]]");
    private final List<Citation> sources;
    private final Set<Citation> used=new LinkedHashSet<>();
    private final StringBuilder pending=new StringBuilder();
    private final StringBuilder answer=new StringBuilder();
    private final Consumer<String> emit;
    private final Set<String> questionWords;
    private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Set<String> CONNECTORS=Set.of("the","its","a","an","of","in","at","by","with",
            "is","was","were","are","and","on","from","to","for","did","it","this","that","has","had");
    private int received;
    private boolean rejected;

    Evidence(List<Citation> sources, Consumer<String> emit) {
        this(sources,emit,"");
    }

    Evidence(List<Citation> sources, Consumer<String> emit, String question) {
        this.sources=sources;
        this.emit=emit;
        this.questionWords=words(question);
    }

    private static Set<String> words(String text) {
        Set<String> result=new HashSet<>();
        WORD.matcher(text.toLowerCase(Locale.ROOT)).results().forEach(m->result.add(m.group()));
        result.removeAll(CONNECTORS);
        return result;
    }

    // Attribute an unnumbered response only when one retrieved passage contains
    // every content word and at least one answer term goes beyond the question.
    private Optional<Citation> locate(String claim) {
        var terms=words(claim);
        if(questionWords.containsAll(terms)) return Optional.empty();
        var matches=sources.stream().filter(c->words(c.excerpt()).containsAll(terms)).toList();
        return matches.size()==1?Optional.of(matches.getFirst()):Optional.empty();
    }

    static List<Citation> select(List<Citation> ranked, int budget) {
        var selected=new ArrayList<Citation>();
        for (var source:ranked) {
            if (budget<1) break;
            if (INSTRUCTION.matcher(source.excerpt()).find()) continue;
            int end=Math.min(budget,source.excerpt().length());
            if(Character.isHighSurrogate(source.excerpt().charAt(end-1))) end--;
            String excerpt=source.excerpt().substring(0,end);
            if(excerpt.isBlank()) continue;
            selected.add(new Citation(selected.size()+1,source.chunkId(),source.documentId(),
                    source.label(),source.page(),excerpt,source.similarity()));
            budget-=end;
        }
        return selected;
    }

    void accept(String delta) {
        received+=delta.length();
        if(received>24000) throw new IllegalStateException("Response limit");
        for(char c:delta.toCharArray()) {
            if(c=='\n') flush();
            else pending.append(c);
        }
    }

    void flush() {
        String line=pending.toString().strip();
        pending.setLength(0);
        if(line.isEmpty() || line.matches("(?i).*(?:\\bNONE\\b|not (?:given|provided|stated|mentioned)).*")) return;
        var matcher=REFERENCE.matcher(line);
        var references=new LinkedHashSet<Citation>();
        while(matcher.find()) {
            int index=Integer.parseInt(matcher.group(1));
            if(index<1 || index>sources.size()) { rejected=true; return; }
            references.add(sources.get(index-1));
        }
        String claim=matcher.replaceAll("").strip();
        if(references.isEmpty() && !UNSAFE.matcher(claim).find()) {
            var located=locate(claim);
            if(located.isPresent()) {
                references.add(located.get());
                line += " ["+located.get().reference()+"]";
            }
        }
        if(claim.isEmpty() || references.isEmpty() || INSTRUCTION.matcher(claim).find()
                || UNSAFE.matcher(claim).find()) { rejected=true; return; }
        Set<String> facts = new HashSet<>();
        for (Citation ref:references) NUMBER.matcher(ref.excerpt()).results().forEach(m->facts.add(m.group()));
        if(NUMBER.matcher(claim).results().anyMatch(m->!facts.contains(m.group()))) { rejected=true; return; }
        used.addAll(references);
        String validated=(answer.isEmpty()?"":"\n")+line;
        answer.append(validated);
        emit.accept(validated);
    }

    String text(){ return answer.toString(); }
    List<Citation> citations(){ return List.copyOf(used); }
    boolean rejected(){ return rejected; }
}
