package com.luma.ai;

import com.luma.auth.AccountProblem;
import com.luma.auth.AccountService.Profile;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.*;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/v1/me/research")
class ResearchController {
    private final ResearchService service;
    private final ResearchStore store;
    private final ResearchIndex index;
    private final ResearchSettings config;
    private final UsageLedger usage;
    private final JsonMapper json;

    ResearchController(ResearchService service, ResearchStore store, ResearchIndex index,
                       ResearchSettings config, UsageLedger usage, JsonMapper json) {
        this.service=service;
        this.store=store;
        this.index=index;
        this.config=config;
        this.usage=usage;
        this.json=json;
    }

    record Workspace(boolean enabled,String model,List<ResearchIndex.Source> sources,int used,int limit) {}
    record Event(String type,String text,UUID conversationId) {}

    @GetMapping
    Workspace workspace(@AuthenticationPrincipal Profile user) {
        return new Workspace(config.enabled(),config.chatModel(),config.enabled()?index.sources(user.id()):List.of(),
                usage.used(user.id(),"ASK"),config.dailyQuestions());
    }

    @PostMapping("/sources/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void retry(@AuthenticationPrincipal Profile user,@PathVariable UUID id) {
        index.retry(user.id(),id);
    }

    @GetMapping("/conversations")
    List<ResearchStore.ThreadInfo> list(@AuthenticationPrincipal Profile user,
               @RequestParam(defaultValue="0") @Min(0) @Max(10000) int page) {
        return store.threads(user.id(),page);
    }

    @GetMapping("/conversations/{id}")
    ResearchStore.History history(@AuthenticationPrincipal Profile user,@PathVariable UUID id) {
        return store.history(user.id(),id);
    }

    @DeleteMapping("/conversations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Profile user,@PathVariable UUID id) {
        store.delete(user.id(),id);
    }

    // Flush checked claims. Never expose the raw model stream.
    @PostMapping("/ask")
    void ask(@AuthenticationPrincipal Profile user, @Valid @RequestBody ResearchService.Question input,
             HttpServletResponse response) throws IOException {
        response.setContentType("application/x-ndjson;charset=UTF-8");
        response.setHeader("X-Accel-Buffering","no");
        response.setHeader("Cache-Control","no-store");
        var out=response.getOutputStream();
        try {
            var result=service.ask(user.id(),input,delta->send(out,new Event("claim",delta,null)));
            send(out,new Event("done",result.answer().outcome(),result.conversationId()));
        } catch(UncheckedIOException disconnected) {
            // The client closed the stream.
        } catch(RuntimeException failure) {
            var error=failure instanceof AccountProblem p?p:
                    new AccountProblem(HttpStatus.SERVICE_UNAVAILABLE,"The model or index is unavailable. Try again later.");
            if(!response.isCommitted()) {
                response.resetBuffer();
                response.setContentType("application/problem+json");
                throw error;
            }
            send(out,new Event("error",error.getMessage(),null));
        }
    }

    private void send(OutputStream out,Event event) {
        try {
            out.write(json.writeValueAsBytes(event));
            out.write('\n');
            out.flush();
        } catch(IOException error) { throw new UncheckedIOException(error); }
    }
}
