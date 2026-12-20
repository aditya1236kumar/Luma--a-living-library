package com.luma.ai;

import com.luma.DatabaseTestSupport;
import com.luma.auth.AccountProblem;
import com.luma.users.User;
import com.luma.users.UserRepository;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.luma.ai.ResearchService.*;

@Transactional
@TestPropertySource(properties={"luma.research.worker=false","luma.research.chat-url=http://localhost:1111/v1",
        "luma.research.embedding-url=http://localhost:1112/v1","luma.research.embedding-model=test",
        "luma.research.chat-model=test","luma.research.daily-questions=2"})
class ResearchTest extends DatabaseTestSupport {
    @DynamicPropertySource
    static void enable(DynamicPropertyRegistry properties) {
        properties.add("luma.research.enabled",()->true);
    }

    @MockitoBean AiModels models;
    @Autowired ResearchIndex index;
    @Autowired ResearchService service;
    @Autowired ResearchStore store;
    @Autowired UsageLedger ledger;
    @Autowired JdbcTemplate sql;
    @Autowired UserRepository users;
    @Autowired jakarta.persistence.EntityManager em;

    private UUID user,other,doc,secret;
    private UUID reader() {
        return users.save(new User(UUID.randomUUID()+"@example.invalid","Reader",null)).getId();
    }
    private UUID create(UUID owner, String passage) {
        UUID id=sql.queryForObject("""
                INSERT INTO documents(user_id,display_name,storage_key,size_bytes,rights_basis,status)
                VALUES (?,'Study',?,50,'OWNED','READY') RETURNING id
                """,UUID.class,owner,UUID.randomUUID().toString());
        sql.update("INSERT INTO document_chunks(document_id,ordinal,page_start,page_end,content) VALUES (?,0,4,4,?)",id,passage);
        return id;
    }

    @BeforeEach
    void setup() {
        user=reader();
        other=reader();
        em.flush();
        doc=create(user,"Rowan found 47 nests in June.");
        secret=create(other,"Hidden private text.");
        when(models.embed(anyString())).thenReturn(new AiModels.Vector(new float[]{1,0,0},5));
        index.tick();
        index.tick();
        clearInvocations(models);
    }

    private Question ask(UUID id) { return new Question(Task.ASK,"How many nests?",List.of(id),null); }

    @Test
    void sharedBudgetBlocksOtherReadersBeforeBillingAndSurvivesAccountDeletion() {
        sql.update("""
                INSERT INTO ai_daily_budget VALUES ((now() AT TIME ZONE 'UTC')::date,'ASK',99)
                ON CONFLICT (usage_day,operation) DO UPDATE SET units=99
                """);
        var reservation = ledger.reserve(other, "ASK", "fixture");
        ledger.finish(reservation, System.nanoTime(), "FAILED", null, null);
        sql.update("DELETE FROM users WHERE id=?", other);
        assertThatThrownBy(() -> service.ask(user,ask(doc),ignored -> {}))
                .isInstanceOf(AccountProblem.class).hasMessageContaining("service AI budget");
        verifyNoInteractions(models);
        assertThat(ledger.used(user,"ASK")).isZero();
    }

    @Test
    void rejectsAnotherQuestionDuringGenerationAndReleasesOnFailure() {
        when(models.generate(anyString(),anyString(),any())).thenAnswer(call -> {
            assertThatThrownBy(() -> service.ask(user,ask(doc),ignored -> {}))
                    .isInstanceOf(AccountProblem.class).hasMessageContaining("already running");
            throw new IllegalStateException("Provider offline");
        });
        for(int i=0;i<2;i++) {
            assertThatThrownBy(() -> service.ask(user,ask(doc),ignored -> {})).hasMessage("Provider offline");
        }
        verify(models,times(2)).embed(anyString());
    }

    @Test
    void unauthorizedSourcesAreStoppedBeforeProviders() {
        assertThatThrownBy(()->service.ask(user,ask(secret),s->{})).isInstanceOf(AccountProblem.class);
        assertThatThrownBy(()->service.ask(user,new Question(Task.COMPARE,"",List.of(doc,secret),null),s->{}))
                .isInstanceOf(AccountProblem.class);
        verifyNoInteractions(models);
        assertThat(store.rank(user,List.of(doc,secret),index.model(),new float[]{1,0,0},false,6,0))
                .extracting(ResearchStore.Citation::documentId).containsExactly(doc);
    }

    @Test
    void citationsSurviveReloadAndDeletingSourcePurgesHistory() {
        when(models.generate(anyString(),anyString(),any())).thenAnswer(call->{
            Consumer<String> stream=call.getArgument(2);
            stream.accept("Rowan found 47 nests ");
            stream.accept("[1].\n");
            return new AiModels.Tokens(40,10);
        });
        var messages=new ArrayList<String>();
        var result=service.ask(user,ask(doc),messages::add);
        assertThat(messages).containsExactly("Rowan found 47 nests [1].");
        var id=result.conversationId();
        var saved=store.history(user,id).messages().getLast();
        assertThat(saved.citations().getFirst().page()).isEqualTo(4);
        assertThat(saved.inputTokens()).isEqualTo(45);
        assertThatThrownBy(()->store.history(other,id)).isInstanceOf(AccountProblem.class);
        assertThatThrownBy(()->store.delete(other,id)).isInstanceOf(AccountProblem.class);
        service.ask(user,new Question(Task.ASK,"And when?",List.of(doc),id),s->{});
        assertThat(store.history(user,id).messages()).hasSize(4);
        assertThatThrownBy(()->service.ask(user,ask(doc),s->{})).isInstanceOf(AccountProblem.class)
                .hasMessageContaining("limit");
        sql.update("DELETE FROM documents WHERE id=?",doc);
        assertThat(store.threads(user,0)).isEmpty();
    }

    @Test
    void lowSimilaritySkipsGeneration() {
        when(models.embed(anyString())).thenReturn(new AiModels.Vector(new float[]{0,1,0},3));
        var result=service.ask(user,ask(doc),s->fail("Unexpected claim"));
        assertThat(result.answer().outcome()).isEqualTo("INSUFFICIENT");
        verify(models,never()).generate(anyString(),anyString(),any());
    }

    @Test
    void aComparisonRequiresEvidenceFromEachDocument() {
        UUID second=create(user,"Kite found 19 nests.");
        index.tick();
        when(models.generate(anyString(),anyString(),any())).thenAnswer(call->{
            Consumer<String> stream=call.getArgument(2);
            stream.accept("Nests [1]\n");
            return new AiModels.Tokens(30,5);
        });
        var result=service.ask(user,new Question(Task.COMPARE,"",List.of(doc,second),null),
                s->fail("An incomplete comparison cannot be streamed"));
        assertThat(result.answer().outcome()).isEqualTo("UNVERIFIED");
    }

    @Test
    void providerFailureDoesNotInventAnswers() {
        UUID second=create(user,"Kite found 19 nests.");
        index.tick();
        when(models.generate(anyString(),anyString(),any())).thenThrow(new IllegalStateException("timeout"));
        assertThatThrownBy(()->service.ask(user,new Question(Task.COMPARE,"",List.of(doc,second),null),s->{}))
                .isInstanceOf(IllegalStateException.class).hasMessage("timeout");
        assertThat(store.threads(user,0)).isEmpty();
    }
}
