package com.campuscore.ai;

import com.campuscore.ai.AiAssistantService.*;
import com.campuscore.common.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ai")
public class AiController {
    private final AiAssistantService assistant;
    private final CurrentUser currentUser;
    private final com.campuscore.coursework.SectionAccess sections;
    private final org.springframework.jdbc.core.simple.JdbcClient jdbc;

    public AiController(AiAssistantService assistant, CurrentUser currentUser, com.campuscore.coursework.SectionAccess sections,
                        org.springframework.jdbc.core.simple.JdbcClient jdbc) {
        this.sections = sections;
        this.jdbc = jdbc;
        this.assistant = assistant;
        this.currentUser = currentUser;
    }

    public record ChatRequest(@NotBlank @Size(max = 4000) String message) {}

    @GetMapping("/status")
    public Status status() { return assistant.status(); }

    @GetMapping("/history")
    public List<ChatTurn> history() { return assistant.history(currentUser.id()); }

    @DeleteMapping("/history")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear() { assistant.clear(currentUser.id()); }

    @PostMapping("/chat")
    public Reply chat(@Valid @RequestBody ChatRequest request) {
        return assistant.chat(currentUser.id(), request.message());
    }

    /**
     * AI-06: Server-Sent Events. "delta" events carry text as it is written; one "reply" event carries the
     * whole answer with any suggested actions. The signed-in user is carried over to the worker thread.
     */
    @PostMapping(value = "/chat/stream", produces = org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE)
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter stream(@Valid @RequestBody ChatRequest request) {
        long userId = currentUser.id();
        var emitter = new org.springframework.web.servlet.mvc.method.annotation.SseEmitter(180_000L);
        var security = org.springframework.security.core.context.SecurityContextHolder.getContext();
        Thread.ofVirtual().start(() -> {
            org.springframework.security.core.context.SecurityContextHolder.setContext(security);
            try {
                Reply reply = assistant.chat(userId, request.message(), delta -> {
                    try {
                        emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event().name("delta")
                                .data(java.util.Map.of("text", delta)));
                    } catch (java.io.IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
                emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event().name("reply").data(reply));
                emitter.complete();
            } catch (Exception e) {
                try {
                    emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event().name("error")
                            .data(java.util.Map.of("message", "The assistant could not answer. Try again.")));
                } catch (Exception ignored) { }
                emitter.completeWithError(e);
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        });
        return emitter;
    }

    /** AI-07: a draft the instructor edits before saving; never sent to the student automatically. */
    @PostMapping("/feedback-draft/{submissionId}")
    public AiAssistantService.FeedbackDraft feedbackDraft(@PathVariable long submissionId) {
        sections.requireStaff(submissionSection(submissionId));
        return assistant.feedbackDraft(submissionId);
    }

    private long submissionSection(long submissionId) {
        return jdbc.sql("SELECT a.section_id FROM submission s JOIN assignment a ON a.id = s.assignment_id WHERE s.id = ?")
                .param(submissionId).query(Long.class).optional()
                .orElseThrow(() -> new com.campuscore.common.NotFoundException("Submission", submissionId));
    }
}
