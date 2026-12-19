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

    public AiController(AiAssistantService assistant, CurrentUser currentUser) {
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
}
