package com.searchjob.chat.adapter.out.persistence;

import com.mongodb.client.MongoClients;
import com.searchjob.chat.domain.model.ApplicationContext;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.Conversation;
import com.searchjob.chat.domain.model.ConversationSnapshot;
import com.searchjob.chat.domain.model.LastMessagePreview;
import de.bwaldvogel.mongo.MongoServer;
import de.bwaldvogel.mongo.backend.memory.MemoryBackend;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class MessageEditDeleteMongoTest {

    private static final Instant NOW = Instant.parse("2026-12-17T09:00:00Z");
    private static final Duration TTL = Duration.ofDays(90);

    @Test
    void should_persistEditRecallAndConditionalLastMessagePreview_when_usingMongoAdapters() {
        MongoServer server = new MongoServer(new MemoryBackend());
        try (var client = MongoClients.create(server.bindAndGetConnectionString())) {
            MongoTemplate mongo = new MongoTemplate(client, "test_chat_edit_delete");
            ConversationMongoAdapter convAdapter = new ConversationMongoAdapter(mongo);
            MessageMongoAdapter msgAdapter = new MessageMongoAdapter(mongo);

            ApplicationContext ctx = new ApplicationContext(
                    "app-1", "job-1", "co-1", "cand-1", "submitted",
                    new ConversationSnapshot("Java Dev", "TalentAI", null, "Anh Quân", null));
            Conversation conv = Conversation.initiate(ctx, "rec-1", NOW, TTL);
            ChatMessage msg = ChatMessage.createText(conv.id(), "rec-1", "cmsg-1", "Tin gốc", NOW, NOW.plus(TTL), null, null);
            msgAdapter.saveIdempotent(msg);
            conv.applyNewMessage(msg, NOW, TTL);
            convAdapter.save(conv);

            // Edit message atomically
            Instant editedAt = NOW.plus(Duration.ofMinutes(5));
            ChatMessage edited = msgAdapter.updateContent(conv.id(), msg.id(), "rec-1", "Tin đã sửa", editedAt)
                    .orElseThrow();
            assertThat(edited.content()).isEqualTo("Tin đã sửa");
            assertThat(edited.isEdited()).isTrue();
            assertThat(edited.editedAt()).isEqualTo(editedAt);
            assertThat(edited.isDeleted()).isFalse();

            assertThat(convAdapter.updateLastMessagePreviewIfMatch(conv.id(), msg.id(), "Tin đã sửa")).isTrue();
            assertThat(convAdapter.findById(conv.id()).orElseThrow().lastMessage().preview()).isEqualTo("Tin đã sửa");

            // Another user cannot edit or recall
            assertThat(msgAdapter.updateContent(conv.id(), msg.id(), "cand-1", "Hack", editedAt)).isEmpty();
            assertThat(msgAdapter.markDeleted(conv.id(), msg.id(), "cand-1", editedAt)).isEmpty();

            // Recall message atomically wipes content and unsets editedAt
            Instant deletedAt = NOW.plus(Duration.ofMinutes(20));
            ChatMessage recalled = msgAdapter.markDeleted(conv.id(), msg.id(), "rec-1", deletedAt)
                    .orElseThrow();
            assertThat(recalled.content()).isEmpty();
            assertThat(recalled.isDeleted()).isTrue();
            assertThat(recalled.deletedAt()).isEqualTo(deletedAt);
            assertThat(recalled.isEdited()).isFalse();
            assertThat(recalled.editedAt()).isNull();

            // Cannot edit or recall again once deleted
            assertThat(msgAdapter.updateContent(conv.id(), msg.id(), "rec-1", "Sửa lại", deletedAt)).isEmpty();
            assertThat(msgAdapter.markDeleted(conv.id(), msg.id(), "rec-1", deletedAt)).isEmpty();

            // Update lastMessage preview only matches when messageId is still lastMsg.id
            assertThat(convAdapter.updateLastMessagePreviewIfMatch(
                    conv.id(), msg.id(), LastMessagePreview.RECALLED_PREVIEW_TEXT)).isTrue();
            assertThat(convAdapter.findById(conv.id()).orElseThrow().lastMessage().preview())
                    .isEqualTo(LastMessagePreview.RECALLED_PREVIEW_TEXT);
            assertThat(convAdapter.updateLastMessagePreviewIfMatch(conv.id(), "non-matching-id", "Ignored")).isFalse();
        } finally {
            server.shutdownNow();
        }
    }
}
