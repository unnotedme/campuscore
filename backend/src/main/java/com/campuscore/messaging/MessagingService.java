package com.campuscore.messaging;

import com.campuscore.auth.AppUser;
import com.campuscore.auth.AppUserRepository;
import com.campuscore.auth.Role;
import com.campuscore.catalog.ClassSectionRepository;
import com.campuscore.common.CurrentUser;
import com.campuscore.common.ForbiddenException;
import com.campuscore.common.NotFoundException;
import com.campuscore.enrollment.EnrollmentRepository;
import com.campuscore.enrollment.EnrollmentStatus;
import com.campuscore.messaging.MessagingDtos.*;
import com.campuscore.notification.NotificationService;
import com.campuscore.student.Student;
import com.campuscore.student.StudentRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Student ↔ professor chat (MSG-01, MSG-02). */
@Service
public class MessagingService {
    private final ConversationRepository conversations;
    private final ConversationParticipantRepository participants;
    private final MessageRepository messages;
    private final AppUserRepository users;
    private final StudentRepository students;
    private final EnrollmentRepository enrollments;
    private final ClassSectionRepository sections;
    private final NotificationService notifications;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final org.springframework.context.ApplicationEventPublisher events;

    public MessagingService(ConversationRepository conversations, ConversationParticipantRepository participants,
                            MessageRepository messages, AppUserRepository users, StudentRepository students,
                            EnrollmentRepository enrollments, ClassSectionRepository sections,
                            NotificationService notifications, CurrentUser currentUser, Clock clock,
                            org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
        this.conversations = conversations;
        this.participants = participants;
        this.messages = messages;
        this.users = users;
        this.students = students;
        this.enrollments = enrollments;
        this.sections = sections;
        this.notifications = notifications;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ConversationDto> myConversations() {
        long me = currentUser.id();
        return conversations.findForUser(me).stream().map(c -> toDto(c, me)).toList();
    }

    @Transactional(readOnly = true)
    public long unreadTotal() {
        return myConversations().stream().mapToLong(ConversationDto::unread).sum();
    }

    /** People the caller may start a conversation with (MSG-01). */
    @Transactional(readOnly = true)
    public List<Contact> contacts() {
        long me = currentUser.id();
        Map<Long, Contact> out = new LinkedHashMap<>();
        if (currentUser.isStudent()) {
            students.findByUserId(me).ifPresent(st -> enrollments.findAllActiveForStudent(st.getId()).forEach(e -> {
                AppUser prof = e.getSection().getInstructor();
                if (prof != null) out.putIfAbsent(prof.getId(), new Contact(prof.getId(), prof.getFullName(),
                        "PROFESSOR", e.getSection().label(), e.getSection().getId()));
            }));
            students.findByUserId(me).map(Student::getAdvisorId).flatMap(users::findById).ifPresent(adv ->
                    out.putIfAbsent(adv.getId(), new Contact(adv.getId(), adv.getFullName(), "ADVISOR", "Your advisor", null)));
        } else if (currentUser.isProfessor()) {
            sections.findByInstructorIdOrderByTermStartDateDescCourseCodeAsc(me).forEach(s ->
                    enrollments.findRoster(s.getId(), List.of(EnrollmentStatus.ENROLLED, EnrollmentStatus.WAITLISTED))
                            .forEach(e -> out.putIfAbsent(e.getStudent().getUser().getId(),
                                    new Contact(e.getStudent().getUser().getId(), e.getStudent().getUser().getFullName(),
                                            "STUDENT", s.label(), s.getId()))));
        } else if (currentUser.isAdvisor()) {
            students.findByAdvisorId(me).forEach(st -> out.putIfAbsent(st.getUser().getId(),
                    new Contact(st.getUser().getId(), st.getUser().getFullName(), "STUDENT", "Advisee", null)));
        } else {
            users.findAll().stream().filter(u -> u.getId() != me)
                    .forEach(u -> out.put(u.getId(), new Contact(u.getId(), u.getFullName(), u.getRole().name(), null, null)));
        }
        return new ArrayList<>(out.values());
    }

    @Transactional
    public ConversationDto start(StartConversation r) {
        long me = currentUser.id();
        AppUser recipient = users.findById(r.recipientUserId())
                .orElseThrow(() -> new NotFoundException("User", r.recipientUserId()));
        if (recipient.getId() == me) throw new IllegalArgumentException("You cannot message yourself");
        if (!mayContact(me, recipient)) {
            throw new ForbiddenException("You can only message people you share a class with");
        }
        Instant now = clock.instant();
        Conversation c = conversations.save(new Conversation(r.subject().trim(), r.sectionId(), now));
        participants.save(new ConversationParticipant(c.getId(), me, now));
        participants.save(new ConversationParticipant(c.getId(), recipient.getId(), null));
        post(c, me, r.body());
        return toDto(c, me);
    }

    @Transactional
    public List<MessageDto> read(long conversationId) {
        long me = currentUser.id();
        ConversationParticipant p = membership(conversationId, me);
        p.setLastReadAt(clock.instant());
        Map<Long, String> names = new HashMap<>();
        return messages.findByConversationIdOrderBySentAtAsc(conversationId).stream()
                .map(m -> new MessageDto(m.getId(), m.getSenderId(),
                        names.computeIfAbsent(m.getSenderId(), id -> users.findById(id).map(AppUser::getFullName).orElse("?")),
                        m.getBody(), m.getSentAt(), m.getSenderId() == me))
                .toList();
    }

    @Transactional
    public MessageDto send(long conversationId, String body) {
        long me = currentUser.id();
        membership(conversationId, me).setLastReadAt(clock.instant());
        Conversation c = conversations.findById(conversationId).orElseThrow();
        Message m = post(c, me, body);
        return new MessageDto(m.getId(), me, users.findById(me).map(AppUser::getFullName).orElse("?"),
                m.getBody(), m.getSentAt(), true);
    }

    private Message post(Conversation c, long senderId, String body) {
        Instant now = clock.instant();
        Message m = messages.save(new Message(c.getId(), senderId, body.trim(), now));
        c.setUpdatedAt(now);
        String sender = users.findById(senderId).map(AppUser::getFullName).orElse("Someone");
        String preview = body.length() > 120 ? body.substring(0, 117) + "…" : body;
        for (ConversationParticipant p : participants.findByConversationId(c.getId())) {
            // LIV-01: open chat windows refresh at once, whatever the notification preferences say
            events.publishEvent(new com.campuscore.live.LiveEvent(p.getUserId(),
                    Map.of("type", "message", "conversationId", c.getId())));
            if (p.getUserId() != senderId) {
                notifications.notify(p.getUserId(), "NEW_MESSAGE", "New message from " + sender, preview,
                        "/messages/" + c.getId());
            }
        }
        return m;
    }

    private boolean mayContact(long me, AppUser recipient) {
        if (currentUser.isAdmin() || recipient.getRole() == Role.ADMIN) return true;
        if (currentUser.isStudent() && recipient.getRole() == Role.PROFESSOR) {
            return students.findByUserId(me).map(st -> enrollments.findAllActiveForStudent(st.getId()).stream()
                    .anyMatch(e -> e.getSection().isTaughtBy(recipient.getId()))).orElse(false);
        }
        if (currentUser.isStudent() && recipient.getRole() == Role.ADVISOR) {
            return students.findByUserId(me).map(st -> recipient.getId().equals(st.getAdvisorId())).orElse(false);
        }
        if (currentUser.isAdvisor() && recipient.getRole() == Role.STUDENT) {
            return students.findByUserId(recipient.getId()).map(st -> Long.valueOf(me).equals(st.getAdvisorId())).orElse(false);
        }
        if (currentUser.isProfessor() && recipient.getRole() == Role.STUDENT) {
            return students.findByUserId(recipient.getId())
                    .map(st -> enrollments.isStudentOfInstructor(st.getId(), me)).orElse(false);
        }
        return false;
    }

    private ConversationParticipant membership(long conversationId, long userId) {
        if (!conversations.existsById(conversationId)) throw new NotFoundException("Conversation", conversationId);
        return participants.findByConversationIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new ForbiddenException("You are not part of this conversation"));
    }

    private ConversationDto toDto(Conversation c, long me) {
        List<Participant> people = participants.findByConversationId(c.getId()).stream()
                .map(p -> users.findById(p.getUserId()).orElseThrow())
                .map(u -> new Participant(u.getId(), u.getFullName(), u.getRole().name()))
                .toList();
        Instant lastRead = participants.findByConversationIdAndUserId(c.getId(), me)
                .map(ConversationParticipant::getLastReadAt).orElse(null);
        String last = messages.findFirstByConversationIdOrderBySentAtDesc(c.getId()).map(Message::getBody).orElse("");
        return new ConversationDto(c.getId(), c.getSubject(), c.getSectionId(), people, last, c.getUpdatedAt(),
                lastRead == null
                ? messages.countByConversationIdAndSenderIdNot(c.getId(), me)
                : messages.countUnread(c.getId(), me, lastRead));
    }
}
