package com.luma.ai;

import com.luma.DatabaseTestSupport;
import com.luma.users.User;
import com.luma.users.UserRepository;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named="luma.eval",matches="true")
@TestPropertySource(properties={
        "luma.research.enabled=true","luma.research.worker=false","luma.research.chat-key=",
        "luma.research.embedding-key=","luma.research.embedding-url=http://127.0.0.1:18182/v1",
        "luma.research.chat-url=http://127.0.0.1:18181/v1","luma.research.embedding-model=all-minilm",
        "luma.research.chat-model=qwen2.5","luma.research.top-k=2","luma.research.min-score=0.35",
        "luma.research.max-tokens=128"})
class ResearchEvaluationTest extends DatabaseTestSupport {
    @DynamicPropertySource
    static void dimensions(DynamicPropertyRegistry registry) {
        registry.add("luma.embedding.dimensions",()->384);
        registry.add("luma.research.enabled",()->true);
    }

    @Autowired ResearchIndex index;
    @Autowired ResearchService service;
    @Autowired AiModels models;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate sql;
    @Autowired JsonMapper json;

    record Sample(String name,String text) {}
    record Known(String question,int source,String fact) {}
    record Dataset(List<Sample> documents,List<Known> cases) {}
    record Measurement(String question,int gold, List<Integer> ranked, List<Integer> cited,
                       String outcome, String answer, boolean factPresent, long retrievalMs, long totalMs) {}

    @Test
    @Transactional
    void evaluate() throws Exception {
        var data=json.readValue(getClass().getResourceAsStream("/research.json"),Dataset.class);
        UUID owner=users.save(new User(UUID.randomUUID()+"@example.invalid","Evaluation",null)).getId();
        entityManager.flush();
        List<UUID> ids=new ArrayList<>();
        for (var sample:data.documents()) {
            UUID doc=sql.queryForObject("""
                    INSERT INTO documents(user_id,display_name,storage_key,size_bytes,rights_basis,status)
                    VALUES (?,?,?,?,'OWNED','READY') RETURNING id
                    """,UUID.class,owner,sample.name(),UUID.randomUUID().toString(),sample.text().length());
            ids.add(doc);
            sql.update("INSERT INTO document_chunks(document_id,ordinal,page_start,page_end,content) VALUES (?,0,1,1,?)",
                    doc,sample.text());
        }
        assertThat(models.embed(data.documents().getFirst().text()).values()).hasSize(384);
        for (int i=0;i<ids.size();i++) index.tick();
        assertThat(index.sources(owner)).hasSize(ids.size()).allMatch(s->s.state().equals("INDEXED"));
        List<Measurement> rows=new ArrayList<>();
        for (var known:data.cases()) {
            long start=System.nanoTime();
            var result=service.ask(owner,new ResearchService.Question(ResearchService.Task.ASK,known.question(),ids,null),s->{});
            long latency=UsageLedger.millis(start);
            var answer=result.answer();
            var ranked=result.ranked().stream().map(c->ids.indexOf(c.documentId())).toList();
            var cited=answer.citations().stream().map(c->ids.indexOf(c.documentId())).toList();
            rows.add(new Measurement(known.question(),known.source(),ranked,cited,answer.outcome(),answer.text(),
                    !known.fact().isEmpty() && answer.text().toLowerCase(Locale.ROOT).contains(known.fact()),
                    answer.retrievalMs(),latency));
        }
        Files.writeString(Path.of("target","research-results.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(rows));
    }

    @Autowired jakarta.persistence.EntityManager entityManager;
}
