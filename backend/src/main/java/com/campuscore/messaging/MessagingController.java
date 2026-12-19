package com.campuscore.messaging;

import com.campuscore.messaging.MessagingDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/conversations")
public class MessagingController {
    private final MessagingService messaging;

    public MessagingController(MessagingService messaging) {
        this.messaging = messaging;
    }

    @GetMapping
    public List<ConversationDto> list() { return messaging.myConversations(); }

    @GetMapping("/unread-count")
    public Map<String, Long> unread() { return Map.of("count", messaging.unreadTotal()); }

    @GetMapping("/contacts")
    public List<Contact> contacts() { return messaging.contacts(); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationDto start(@Valid @RequestBody StartConversation r) { return messaging.start(r); }

    @GetMapping("/{id}/messages")
    public List<MessageDto> messages(@PathVariable long id) { return messaging.read(id); }

    @PostMapping("/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public MessageDto send(@PathVariable long id, @Valid @RequestBody SendMessage r) { return messaging.send(id, r.body()); }
}
